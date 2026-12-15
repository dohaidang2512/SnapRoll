package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.CoachChatMessage
import com.example.ai.CoachChatUiState
import com.example.ai.EventStoryUiState
import com.example.ai.PhotoAiUiState
import com.example.data.model.FilmPreset
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GeminiStudioBottomSheet(
    eventTitle: String,
    photoCount: Int,
    storyState: EventStoryUiState,
    coachMessages: List<CoachChatMessage>,
    coachUiState: CoachChatUiState,
    initialTab: Int = 0,
    onGenerateRecap: () -> Unit,
    onSendCoachPrompt: (String) -> Unit,
    onClearCoachChat: () -> Unit,
    onCopiedMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var promptInput by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(coachMessages.size, coachMessages.lastOrNull()?.text?.length) {
        if (coachMessages.isNotEmpty() && selectedTab == 1) {
            listState.animateScrollToItem(coachMessages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianBlack,
        contentColor = PureFrost,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = strings.geminiStudioTitle,
                            tint = accentGlow,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = strings.geminiStudioTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = PureFrost
                        )
                        Text(
                            text = eventTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                }

                LiquidGlassPill(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gemini_studio_close_button"),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = strings.doneButton,
                        tint = PureFrost,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Segmented Tabs: Event Recap Story | Shot Coach Chat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassPill(
                    onClick = { selectedTab = 0 },
                    selected = selectedTab == 0,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_tab_recap"),
                    contentPadding = PaddingValues(vertical = 10.dp, horizontal = 12.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = strings.geminiRecapTab,
                            style = MaterialTheme.typography.labelLarge,
                            color = PureFrost,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }

                LiquidGlassPill(
                    onClick = { selectedTab = 1 },
                    selected = selectedTab == 1,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_tab_coach"),
                    contentPadding = PaddingValues(vertical = 10.dp, horizontal = 12.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = strings.geminiCoachTab,
                            style = MaterialTheme.typography.labelLarge,
                            color = PureFrost,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                // TAB 0: STREAMING EVENT RECAP STORY
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.geminiRecapSubtitle(photoCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist
                    )

                    Button(
                        onClick = onGenerateRecap,
                        enabled = storyState !is EventStoryUiState.Loading && storyState !is EventStoryUiState.Streaming,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("gemini_generate_recap_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = PureFrost
                        )
                    ) {
                        if (storyState is EventStoryUiState.Loading || storyState is EventStoryUiState.Streaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = PureFrost,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(strings.geminiDevelopingStory, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(strings.geminiGenerateRecapCta, fontWeight = FontWeight.Bold)
                        }
                    }

                    when (storyState) {
                        is EventStoryUiState.Idle -> {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(16.dp)
                            ) {
                                Text(
                                    text = strings.geminiRecapEmptyHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SilverMist
                                )
                            }
                        }
                        is EventStoryUiState.Loading -> {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(18.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = accentGlow,
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = strings.geminiDevelopingStory,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PureFrost
                                    )
                                }
                            }
                        }
                        is EventStoryUiState.Streaming -> {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(20.dp),
                                rubyAccentBorder = true,
                                contentPadding = PaddingValues(16.dp)
                            ) {
                                Text(
                                    text = storyState.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PureFrost
                                )
                            }
                        }
                        is EventStoryUiState.Success -> {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(20.dp),
                                rubyAccentBorder = true,
                                contentPadding = PaddingValues(16.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = storyState.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PureFrost
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        LiquidGlassPill(
                                            onClick = {
                                                copyToClipboard(context, "SnapRoll Recap", storyState.text)
                                                onCopiedMessage(strings.geminiCopiedToast)
                                            },
                                            modifier = Modifier.testTag("gemini_copy_recap_button"),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = strings.geminiCopyAction, tint = PureFrost, modifier = Modifier.size(16.dp))
                                                Text(strings.geminiCopyAction, style = MaterialTheme.typography.labelMedium, color = PureFrost)
                                            }
                                        }
                                        LiquidGlassPill(
                                            onClick = {
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, storyState.text)
                                                }
                                                context.startActivity(Intent.createChooser(sendIntent, strings.shareButton))
                                            },
                                            modifier = Modifier.testTag("gemini_share_recap_button"),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Filled.Share, contentDescription = strings.shareButton, tint = PureFrost, modifier = Modifier.size(16.dp))
                                                Text(strings.shareButton, style = MaterialTheme.typography.labelMedium, color = PureFrost)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is EventStoryUiState.Error -> {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(18.dp),
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Text(
                                    text = storyState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CrimsonError
                                )
                            }
                        }
                    }
                }
            } else {
                // TAB 1: MULTI-TURN STREAMING SHOT COACH CHAT
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (coachMessages.isEmpty()) {
                        Text(
                            text = strings.geminiCoachIntro,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            strings.geminiCoachQuickPrompts.forEachIndexed { idx, chip ->
                                LiquidGlassPill(
                                    onClick = { onSendCoachPrompt(chip) },
                                    modifier = Modifier.testTag("gemini_quick_prompt_$idx"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = chip,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PureFrost
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            LiquidGlassPill(
                                onClick = onClearCoachChat,
                                modifier = Modifier.testTag("gemini_clear_chat_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = strings.geminiClearChat, tint = SilverMist, modifier = Modifier.size(15.dp))
                                    Text(strings.geminiClearChat, style = MaterialTheme.typography.labelSmall, color = SilverMist)
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(coachMessages, key = { it.id }) { msg ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                                ) {
                                    LiquidGlassSurface(
                                        modifier = Modifier.widthIn(max = 310.dp),
                                        shape = RoundedCornerShape(18.dp),
                                        deepTint = !msg.isUser,
                                        rubyAccentBorder = msg.isUser,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PureFrost
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (coachUiState is CoachChatUiState.Loading && coachMessages.lastOrNull()?.isStreaming != true) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = accentGlow,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = strings.geminiThinking,
                                style = MaterialTheme.typography.labelMedium,
                                color = SilverMist
                            )
                        }
                    }

                    if (coachUiState is CoachChatUiState.Error) {
                        Text(
                            text = coachUiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonError
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = promptInput,
                            onValueChange = { promptInput = it },
                            placeholder = { Text(strings.geminiCoachPlaceholder, color = SilverMist) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gemini_coach_input"),
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PureFrost,
                                unfocusedTextColor = PureFrost,
                                focusedBorderColor = accentGlow,
                                unfocusedBorderColor = ChromeOutline,
                                focusedContainerColor = GraphiteSurface,
                                unfocusedContainerColor = GraphiteSurface
                            )
                        )

                        LiquidGlassPill(
                            onClick = {
                                val text = promptInput.trim()
                                if (text.isNotBlank()) {
                                    promptInput = ""
                                    onSendCoachPrompt(text)
                                }
                            },
                            enabled = promptInput.isNotBlank() && coachUiState !is CoachChatUiState.Loading,
                            selected = promptInput.isNotBlank(),
                            modifier = Modifier.testTag("gemini_coach_send_button"),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = strings.geminiSendAction,
                                tint = PureFrost,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoAiInsightCard(
    state: PhotoAiUiState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val accentGlow = LocalBackgroundTheme.current.resolvedAccentGlow()

    if (state is PhotoAiUiState.Idle) return

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp),
        shape = RoundedCornerShape(22.dp),
        deepTint = true,
        rubyAccentBorder = true,
        contentPadding = PaddingValues(16.dp)
    ) {
        when (state) {
            is PhotoAiUiState.Idle -> Unit
            is PhotoAiUiState.Loading -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = accentGlow,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = strings.geminiAnalyzingPhoto,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PureFrost,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            is PhotoAiUiState.Error -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonError,
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassPill(
                            onClick = onRetry,
                            modifier = Modifier.testTag("lightbox_ai_retry_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = strings.retryButton, tint = PureFrost, modifier = Modifier.size(14.dp))
                                Text(strings.retryButton, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }
                    }
                }
            }
            is PhotoAiUiState.Success -> {
                val insight = state.insight
                val presetDisplay = FilmPreset.fromRaw(insight.recommendedPreset).displayName
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = accentGlow,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = insight.vibeTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = PureFrost,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LiquidGlassPill(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("lightbox_ai_dismiss_button"),
                            contentPadding = PaddingValues(6.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = strings.doneButton, tint = SilverMist, modifier = Modifier.size(14.dp))
                        }
                    }

                    Text(
                        text = insight.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PureFrost
                    )

                    if (insight.filmNote.isNotBlank()) {
                        Text(
                            text = "$presetDisplay · ${insight.filmNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = QuartzAmber
                        )
                    }

                    if (insight.hashtags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            insight.hashtags.forEach { tag ->
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentGlow
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        LiquidGlassPill(
                            onClick = {
                                val fullCaption = buildString {
                                    append(insight.caption)
                                    if (insight.hashtags.isNotEmpty()) {
                                        append("\n\n")
                                        append(insight.hashtags.joinToString(" "))
                                    }
                                }
                                copyToClipboard(context, "SnapRoll Caption", fullCaption)
                                onCopied(strings.geminiCopiedToast)
                            },
                            modifier = Modifier.testTag("lightbox_ai_copy_caption_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = strings.geminiCopyCaption, tint = PureFrost, modifier = Modifier.size(15.dp))
                                Text(strings.geminiCopyCaption, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}
