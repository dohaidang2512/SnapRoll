package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class FilmPreset(
    val displayName: String,
    val stockCode: String,
    val description: String
) {
    NO_FILTER("Original", "RAW · 00", "Natural camera capture without filter or grain"),
    WARM_GOLD("Warm Gold", "GOLD 200", "Golden highlights & vintage warmth"),
    CRISP_FUJI("Crisp Fuji", "SUPERIA 400", "Cool emerald shadows & punchy contrast"),
    BW_RETRO("B&W Retro", "TRI-X 400", "High-contrast silver gelatin monochrome"),
    RUBY_NOIR("Ruby Noir", "CINE 800T", "Moody tungsten shadows & ruby halation");

    companion object {
        fun fromRaw(raw: String?): FilmPreset =
            entries.firstOrNull { it.name == raw } ?: RUBY_NOIR
    }
}

enum class RevealMode {
    INSTANT,
    SCHEDULED;

    companion object {
        fun fromRaw(raw: String?): RevealMode =
            entries.firstOrNull { it.name == raw } ?: INSTANT
    }
}

enum class FlashMode(val label: String) {
    OFF("Off"),
    HARDWARE("Flash"),
    SCREEN_FLASH("Screen");

    companion object {
        fun fromRaw(raw: String?): FlashMode =
            entries.firstOrNull { it.name == raw } ?: OFF
    }
}

enum class GalleryFilter(val label: String) {
    ALL_GUESTS("All Guests"),
    MY_ROLL("My Roll")
}

enum class GallerySort(val label: String) {
    NEWEST("Newest"),
    MOST_LIKED("Most Liked")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class EventDoc(
    @DocumentId val id: String = "",
    val eventCode: String = "",
    val title: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val hostPinHash: String = "",
    val maxShotsPerGuest: Long = 27L,
    val revealMode: String = RevealMode.INSTANT.name,
    val revealAtEpochMs: Long = 0L,
    val totalPhotosCount: Long = 0L,
    val coverBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedRevealMode(): RevealMode = RevealMode.fromRaw(revealMode)

    fun isCurrentlyDeveloping(nowMs: Long = System.currentTimeMillis()): Boolean =
        resolvedRevealMode() == RevealMode.SCHEDULED && revealAtEpochMs > nowMs
}

@Keep
@IgnoreExtraProperties
data class JoinedEventRef(
    @DocumentId val id: String = "",
    val eventCode: String = "",
    val title: String = "",
    val nickname: String = "",
    val role: String = "GUEST",
    val coverBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GuestRollDoc(
    @DocumentId val id: String = "",
    val guestUid: String = "",
    val eventCode: String = "",
    val hostUid: String = "",
    val nickname: String = "",
    val shotsTaken: Long = 0L,
    val maxShots: Long = 27L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EventPhotoDoc(
    @DocumentId val id: String = "",
    val eventCode: String = "",
    val feedKey: String = "",
    val guestUid: String = "",
    val hostUid: String = "",
    val guestName: String = "",
    val preset: String = FilmPreset.RUBY_NOIR.name,
    val dateStampText: String = "",
    val shotNumber: Long = 1L,
    val aspectRatio: Double = 0.75,
    val thumbBase64: String = "",
    val thumbUrl: String = "",
    val fullUrl: String = "",
    val storagePath: String = "",
    val mimeType: String = "image/jpeg",
    val width: Long = 0L,
    val height: Long = 0L,
    val byteSize: Long = 0L,
    val likeCount: Long = 0L,
    val hiddenByHost: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedPreset(): FilmPreset = FilmPreset.fromRaw(preset)
}

@Keep
@IgnoreExtraProperties
data class PhotoPayloadDoc(
    @DocumentId val id: String = "",
    val eventCode: String = "",
    val guestUid: String = "",
    val hostUid: String = "",
    val fullBase64: String = "",
    val fullUrl: String = "",
    val storagePath: String = "",
    val mimeType: String = "image/jpeg",
    val byteSize: Long = 0L,
    val width: Long = 0L,
    val height: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPhotoDoc(
    @DocumentId val id: String = "",
    val photoId: String = "",
    val eventCode: String = "",
    val guestUid: String = "",
    val preset: String = FilmPreset.RUBY_NOIR.name,
    val shotNumber: Long = 1L,
    val fullUrl: String = "",
    val thumbUrl: String = "",
    val thumbBase64: String = "",
    val storagePath: String = "",
    val payloadPath: String = "",
    val mimeType: String = "image/webp",
    val byteSize: Long = 0L,
    val width: Long = 0L,
    val height: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserEventLikeDoc(
    @DocumentId val id: String = "",
    val eventCode: String = "",
    val photoId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferencesDoc(
    @DocumentId val id: String = "settings",
    val language: String = "en",
    val themePreset: String = "OBSIDIAN_RUBY",
    val customHue: Double = 348.0,
    val useCustomHue: Boolean = false,
    val glowIntensity: Double = 0.34,
    val imageVeilAlpha: Double = 0.62,
    val customBgBase64: String = "",
    val defaultPreset: String = FilmPreset.RUBY_NOIR.name,
    val defaultFlashMode: String = FlashMode.OFF.name,
    val dateStampEnabled: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val defaultNickname: String = "",
    val lastEventCode: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Unified UI model representing either a synced Firestore photo or a locally queued offline shot.
 */
data class GalleryPhotoItem(
    val photoId: String,
    val eventCode: String,
    val guestUid: String,
    val hostUid: String,
    val guestName: String,
    val preset: FilmPreset,
    val dateStampText: String,
    val shotNumber: Int,
    val aspectRatio: Float,
    val thumbBase64: String,
    val thumbUrl: String = "",
    val fullUrl: String = "",
    val mimeType: String = "image/jpeg",
    val localThumbPath: String? = null,
    val localFullPath: String? = null,
    val likeCount: Long = 0L,
    val hiddenByHost: Boolean = false,
    val createdAtMs: Long = 0L,
    val uploadStatus: String = "UPLOADED"
)
