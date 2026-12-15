package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ui.i18n.AppLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiDarkroomVM"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class PhotoAiInsight(
    val photoId: String,
    val vibeTitle: String,
    val caption: String,
    val recommendedPreset: String,
    val filmNote: String,
    val hashtags: List<String>
)

sealed interface PhotoAiUiState {
    data object Idle : PhotoAiUiState
    data object Loading : PhotoAiUiState
    data class Success(val insight: PhotoAiInsight) : PhotoAiUiState
    data class Error(val message: String) : PhotoAiUiState
}

sealed interface EventStoryUiState {
    data object Idle : EventStoryUiState
    data object Loading : EventStoryUiState
    data class Streaming(val text: String) : EventStoryUiState
    data class Success(val text: String) : EventStoryUiState
    data class Error(val message: String) : EventStoryUiState
}

data class CoachChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

sealed interface CoachChatUiState {
    data object Idle : CoachChatUiState
    data object Loading : CoachChatUiState
    data class Error(val message: String) : CoachChatUiState
}

class GeminiDarkroomViewModel : ViewModel() {

    private val photoInsightSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "vibeTitle" to Schema.string(description = "A punchy 3 to 5 word editorial film title"),
                "caption" to Schema.string(description = "A warm, authentic social media caption matching the moment"),
                "recommendedPreset" to Schema.enumeration(
                    values = listOf("WARM_GOLD", "CRISP_FUJI", "BW_RETRO", "RUBY_NOIR", "NO_FILTER"),
                    description = "Best matching SnapRoll film stock for this frame's light and mood"
                ),
                "filmNote" to Schema.string(description = "One short sentence explaining the lighting, framing, or film vibe"),
                "hashtags" to Schema.array(
                    items = Schema.string(),
                    description = "3 to 5 concise hashtags without spaces"
                )
            )
        )
    }

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are SnapRoll Darkroom AI, an expert 35mm disposable film photography director and event storyteller. " +
                        "Keep responses vivid, warm, practical, and concise. Always reply in the exact language requested."
                )
            }
        )

    private fun createPhotoInsightModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = photoInsightSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    // Lazy initialization so Firebase.ai is only evaluated upon first inference (never eagerly at construction)
    private val primaryModel by lazy {
        createGeneralModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createGeneralModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val primaryPhotoModel by lazy {
        createPhotoInsightModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackPhotoModel by lazy {
        createPhotoInsightModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val photoInsightCache = mutableMapOf<String, PhotoAiInsight>()

    private val _photoAiState = MutableStateFlow<PhotoAiUiState>(PhotoAiUiState.Idle)
    val photoAiState: StateFlow<PhotoAiUiState> = _photoAiState.asStateFlow()

    private val _eventStoryState = MutableStateFlow<EventStoryUiState>(EventStoryUiState.Idle)
    val eventStoryState: StateFlow<EventStoryUiState> = _eventStoryState.asStateFlow()

    private val _coachMessages = MutableStateFlow<List<CoachChatMessage>>(emptyList())
    val coachMessages: StateFlow<List<CoachChatMessage>> = _coachMessages.asStateFlow()

    private val _coachUiState = MutableStateFlow<CoachChatUiState>(CoachChatUiState.Idle)
    val coachUiState: StateFlow<CoachChatUiState> = _coachUiState.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var nextMessageId = 1L

    private var photoJob: Job? = null
    private var storyJob: Job? = null
    private var coachJob: Job? = null

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun resetPhotoInsightFor(photoId: String?) {
        photoJob?.cancel()
        if (photoId != null && photoInsightCache.containsKey(photoId)) {
            _photoAiState.value = PhotoAiUiState.Success(photoInsightCache.getValue(photoId))
        } else {
            _photoAiState.value = PhotoAiUiState.Idle
        }
    }

    fun analyzePhoto(
        photoId: String,
        bitmap: Bitmap,
        eventTitle: String,
        guestName: String,
        presetName: String,
        language: AppLanguage,
        forceRefresh: Boolean = false
    ) {
        if (!forceRefresh && photoInsightCache.containsKey(photoId)) {
            _photoAiState.value = PhotoAiUiState.Success(photoInsightCache.getValue(photoId))
            return
        }
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _photoAiState.value = PhotoAiUiState.Loading
            try {
                val safeBitmap = scaleBitmapForGemini(bitmap, maxEdge = 960)
                val targetLang = if (language == AppLanguage.VIETNAMESE) "Vietnamese" else "English"
                val prompt = content {
                    image(safeBitmap)
                    text(
                        "Analyze this disposable-camera event photo taken by \"$guestName\" at the event \"$eventTitle\" " +
                            "using film preset \"$presetName\". Write vibeTitle, caption, filmNote, and hashtags in $targetLang. " +
                            "Keep recommendedPreset as one of WARM_GOLD, CRISP_FUJI, BW_RETRO, RUBY_NOIR, or NO_FILTER."
                    )
                }

                val jsonString = runWithFallback(
                    primary = primaryPhotoModel,
                    fallback = fallbackPhotoModel
                ) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }

                if (jsonString.isBlank()) {
                    _photoAiState.value = PhotoAiUiState.Error("Gemini returned an empty photo analysis.")
                    return@launch
                }

                val json = JSONObject(jsonString)
                val hashtagsJson = json.optJSONArray("hashtags")
                val hashtags = buildList {
                    if (hashtagsJson != null) {
                        for (i in 0 until hashtagsJson.length()) {
                            val raw = hashtagsJson.optString(i).trim()
                            if (raw.isNotBlank()) {
                                add(if (raw.startsWith("#")) raw else "#$raw")
                            }
                        }
                    }
                }
                val insight = PhotoAiInsight(
                    photoId = photoId,
                    vibeTitle = json.optString("vibeTitle").ifBlank { eventTitle },
                    caption = json.optString("caption"),
                    recommendedPreset = json.optString("recommendedPreset", "WARM_GOLD"),
                    filmNote = json.optString("filmNote"),
                    hashtags = hashtags
                )
                photoInsightCache[photoId] = insight
                _photoAiState.value = PhotoAiUiState.Success(insight)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Photo analysis timed out after fallback attempt", e)
                _photoAiState.value = PhotoAiUiState.Error("Photo analysis timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini photo analysis failed", e)
                _photoAiState.value = PhotoAiUiState.Error(
                    e.localizedMessage ?: "Failed to analyze photo with Gemini."
                )
            }
        }
    }

    fun generateEventRecap(
        eventTitle: String,
        eventCode: String,
        totalPhotos: Int,
        guestNames: List<String>,
        presetsSummary: String,
        sampleBitmaps: List<Bitmap>,
        language: AppLanguage
    ) {
        storyJob?.cancel()
        storyJob = viewModelScope.launch {
            _eventStoryState.value = EventStoryUiState.Loading
            try {
                val targetLang = if (language == AppLanguage.VIETNAMESE) "Vietnamese" else "English"
                val uniqueGuests = guestNames.distinct().take(12).joinToString(", ").ifBlank { "event guests" }
                val scaledSamples = sampleBitmaps.take(4).map { scaleBitmapForGemini(it, maxEdge = 640) }
                val prompt = content {
                    scaledSamples.forEach { sample -> image(sample) }
                    text(
                        "Write an engaging, nostalgic disposable-camera event recap story in $targetLang for \"$eventTitle\" " +
                            "(code $eventCode). There are $totalPhotos captured film frames from guests including: $uniqueGuests. " +
                            "Film stocks used: $presetsSummary. " +
                            "Structure it cleanly with: 1) A catchy headline, 2) A 2-paragraph vivid darkroom story capturing the vibe of the photos, " +
                            "and 3) Three short shareable quote/caption lines guests can post."
                    )
                }

                val fullText = runWithFallback { model ->
                    _eventStoryState.value = EventStoryUiState.Loading
                    val accumulated = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            _eventStoryState.value = EventStoryUiState.Streaming(accumulated.toString())
                        }
                    }
                    accumulated.toString()
                }

                if (fullText.isNotBlank()) {
                    _eventStoryState.value = EventStoryUiState.Success(fullText)
                } else {
                    _eventStoryState.value = EventStoryUiState.Error("Gemini returned an empty recap.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Event recap timed out after fallback attempt", e)
                _eventStoryState.value = EventStoryUiState.Error("Recap generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Event recap generation failed", e)
                _eventStoryState.value = EventStoryUiState.Error(
                    e.localizedMessage ?: "Failed to generate event recap."
                )
            }
        }
    }

    fun sendShotCoachMessage(
        userPrompt: String,
        eventTitle: String,
        currentPresetName: String,
        shotsRemaining: Int,
        language: AppLanguage
    ) {
        val trimmed = userPrompt.trim()
        if (trimmed.isBlank()) return

        coachJob?.cancel()
        coachJob = viewModelScope.launch {
            val userMsgId = nextMessageId++
            val botMsgId = nextMessageId++
            _coachUiState.value = CoachChatUiState.Loading
            _coachMessages.value = _coachMessages.value + CoachChatMessage(
                id = userMsgId,
                isUser = true,
                text = trimmed
            )

            val targetLang = if (language == AppLanguage.VIETNAMESE) "Vietnamese" else "English"
            val contextualPrompt =
                "[Context: Event=\"$eventTitle\", ActiveFilm=\"$currentPresetName\", ShotsRemaining=$shotsRemaining, ReplyLanguage=$targetLang]\n$trimmed"

            try {
                val replyText = runWithFallback { model ->
                    // Reset any partial streaming bubble on fallback retry
                    _coachMessages.value = _coachMessages.value.filterNot { it.id == botMsgId }
                    val chat = model.startChat(history = chatHistory.toList())
                    val accumulated = StringBuilder()
                    chat.sendMessageStream(contextualPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            val updatedText = accumulated.toString()
                            val withoutBot = _coachMessages.value.filterNot { it.id == botMsgId }
                            _coachMessages.value = withoutBot + CoachChatMessage(
                                id = botMsgId,
                                isUser = false,
                                text = updatedText,
                                isStreaming = true
                            )
                        }
                    }
                    accumulated.toString()
                }

                if (replyText.isNotBlank()) {
                    chatHistory.add(content("user") { text(contextualPrompt) })
                    chatHistory.add(content("model") { text(replyText) })
                    val withoutBot = _coachMessages.value.filterNot { it.id == botMsgId }
                    _coachMessages.value = withoutBot + CoachChatMessage(
                        id = botMsgId,
                        isUser = false,
                        text = replyText,
                        isStreaming = false
                    )
                    _coachUiState.value = CoachChatUiState.Idle
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Received Gemini coach reply (${replyText.length} chars)")
                    }
                } else {
                    _coachMessages.value = _coachMessages.value.filterNot { it.id == botMsgId }
                    _coachUiState.value = CoachChatUiState.Error("Gemini returned an empty reply.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Shot coach timed out after fallback attempt", e)
                _coachMessages.value = _coachMessages.value.filterNot { it.id == botMsgId }
                _coachUiState.value = CoachChatUiState.Error("Shot Coach timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Shot coach message failed", e)
                _coachMessages.value = _coachMessages.value.filterNot { it.id == botMsgId }
                _coachUiState.value = CoachChatUiState.Error(
                    e.localizedMessage ?: "Failed to reach Gemini Shot Coach."
                )
            }
        }
    }

    fun clearCoachChat() {
        coachJob?.cancel()
        chatHistory.clear()
        _coachMessages.value = emptyList()
        _coachUiState.value = CoachChatUiState.Idle
    }

    private fun scaleBitmapForGemini(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxEdge || longest <= 0) return source
        val scale = maxEdge.toFloat() / longest.toFloat()
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }
}
