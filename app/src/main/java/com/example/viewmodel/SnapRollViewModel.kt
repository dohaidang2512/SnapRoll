package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.camera.core.CameraSelector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PendingShotDao
import com.example.data.local.PendingShotEntity
import com.example.data.local.ShotUploadStatus
import com.example.data.model.EventDoc
import com.example.data.model.EventPhotoDoc
import com.example.data.model.FilmPreset
import com.example.data.model.FlashMode
import com.example.data.model.GalleryFilter
import com.example.data.model.GalleryPhotoItem
import com.example.data.model.GallerySort
import com.example.data.model.GuestRollDoc
import com.example.data.model.JoinedEventRef
import com.example.data.model.RevealMode
import com.example.data.model.UiState
import com.example.data.model.UserPreferencesDoc
import com.example.data.remote.DriveApiException
import com.example.data.remote.DriveImageItem
import com.example.data.remote.GoogleDriveService
import com.example.data.remote.SnapRollRepository
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguagePrefs
import com.example.ui.theme.BackgroundThemeConfig
import com.example.ui.theme.BackgroundThemePrefs
import com.example.data.sync.UploadQueueManager
import com.example.media.ExportManager
import com.example.media.ExportProgress
import com.example.media.FilmProcessor
import com.example.media.PhotoBitmapCache
import com.example.web.GuestWebServer
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ActiveTab {
    CAMERA,
    GALLERY
}

data class CameraControlsState(
    val preset: FilmPreset = FilmPreset.RUBY_NOIR,
    val flashMode: FlashMode = FlashMode.OFF,
    val dateStampEnabled: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val isCapturing: Boolean = false,
    val lastCapturedThumbPath: String? = null
)

data class GalleryUiState(
    val filter: GalleryFilter = GalleryFilter.ALL_GUESTS,
    val sort: GallerySort = GallerySort.NEWEST,
    val remotePhotos: List<EventPhotoDoc> = emptyList(),
    val isLoadingFirstPage: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val errorMessage: String? = null
)

data class LightboxState(
    val item: GalleryPhotoItem? = null,
    val fullImageBytes: ByteArray? = null,
    val isLoadingFullRes: Boolean = false,
    val errorMessage: String? = null,
    val isSavingToGallery: Boolean = false
)

data class HostConsoleState(
    val isOpen: Boolean = false,
    val isPinUnlocked: Boolean = false,
    val moderationPhotos: List<EventPhotoDoc> = emptyList(),
    val isLoadingModeration: Boolean = false,
    val guestCount: Int = 0,
    val totalPhotosCount: Long = 0L,
    val pinLockoutUntilMs: Long = 0L,
    val exportProgress: ExportProgress? = null,
    val statusMessage: String? = null
)

data class DriveCloudUiState(
    val isConnected: Boolean = false,
    val autoBackupEnabled: Boolean = false,
    val backupProgress: ExportProgress? = null,
    val lastFolderUrl: String? = null,
    val driveImages: List<DriveImageItem> = emptyList(),
    val isLoadingImages: Boolean = false,
    val importingFileId: String? = null,
    val statusMessage: String? = null
)

class SnapRollViewModel(
    private val appContext: Context,
    private val repository: SnapRollRepository,
    private val pendingShotDao: PendingShotDao,
    val currentUserId: String,
    val currentUserDisplayName: String
) : ViewModel() {

    @Volatile
    private var driveAccessToken: String? = null

    private val driveFolderIdCache = mutableMapOf<String, Pair<String, String>>()

    private val _driveCloudState = MutableStateFlow(
        DriveCloudUiState(
            autoBackupEnabled = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_DRIVE_AUTO_BACKUP, true)
        )
    )
    val driveCloudState: StateFlow<DriveCloudUiState> = _driveCloudState.asStateFlow()

    private val uploadQueueManager = UploadQueueManager(
        context = appContext,
        dao = pendingShotDao,
        repository = repository,
        userId = currentUserId,
        scope = viewModelScope,
        onShotUploaded = { shot, fullBytes ->
            autoBackupShotToDriveIfEnabled(shot, fullBytes)
        }
    )

    @Volatile
    private var currentAccentHex: String = "#E11D48"

    private val guestWebServer = GuestWebServer(
        appContext = appContext,
        repository = repository,
        activeEventProvider = { _activeEvent.value },
        accentHexProvider = { currentAccentHex },
        onWebPhotoUploaded = {
            viewModelScope.launch {
                refreshGallery()
            }
        }
    )

    val webServerUrl: StateFlow<String?> = guestWebServer.baseUrl

    private val _publicWebBaseUrl = MutableStateFlow(
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PUBLIC_WEB_URL, DEFAULT_PUBLIC_WEB_URL)
            ?.ifBlank { DEFAULT_PUBLIC_WEB_URL }
            ?: DEFAULT_PUBLIC_WEB_URL
    )
    val publicWebBaseUrl: StateFlow<String> = _publicWebBaseUrl.asStateFlow()

    // Joined/Hosted Events stream with two-tier Flow error unwrapping
    val joinedEventsState: StateFlow<UiState<List<JoinedEventRef>>> =
        repository.observeJoinedEvents(currentUserId)
            .map<List<JoinedEventRef>, UiState<List<JoinedEventRef>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing joined events", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load your event rolls"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = UiState.Loading
            )

    val likedPhotoIds: StateFlow<Set<String>> =
        repository.observeUserLikes(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptySet())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptySet()
            )

    val cloudPreferences: StateFlow<UserPreferencesDoc?> =
        repository.observeUserPreferences(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing user preferences", firestoreError ?: error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = null
            )

    val unsyncedShots: StateFlow<List<PendingShotEntity>> =
        pendingShotDao.observeUnsyncedForUser(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList()
            )

    val isOnline: StateFlow<Boolean> = uploadQueueManager.isOnline
    val isSyncingQueue: StateFlow<Boolean> = uploadQueueManager.isSyncing

    private val _activeEventCode = MutableStateFlow<String?>(null)
    val activeEventCode: StateFlow<String?> = _activeEventCode.asStateFlow()

    private val _activeEvent = MutableStateFlow<EventDoc?>(null)
    val activeEvent: StateFlow<EventDoc?> = _activeEvent.asStateFlow()

    private val _guestRoll = MutableStateFlow<GuestRollDoc?>(null)
    val guestRoll: StateFlow<GuestRollDoc?> = _guestRoll.asStateFlow()

    private val _eventLocalShots = MutableStateFlow<List<PendingShotEntity>>(emptyList())
    val eventLocalShots: StateFlow<List<PendingShotEntity>> = _eventLocalShots.asStateFlow()

    private val _activeTab = MutableStateFlow(ActiveTab.CAMERA)
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    private val _cameraControls = MutableStateFlow(loadLocalCameraControls())
    val cameraControls: StateFlow<CameraControlsState> = _cameraControls.asStateFlow()

    private val _savedNickname = MutableStateFlow(loadSavedNickname())
    val savedNickname: StateFlow<String> = _savedNickname.asStateFlow()

    private var prefSyncJob: Job? = null
    private var lastAppliedCloudPrefTimestampMs: Long = 0L
    private var cachedThemeConfig: BackgroundThemeConfig = BackgroundThemePrefs.load(appContext)
    private var cachedLanguage: AppLanguage = LanguagePrefs.load(appContext)
    private var cachedLastEventCode: String = loadSavedLastEventCode()

    private val _galleryState = MutableStateFlow(GalleryUiState())
    val galleryState: StateFlow<GalleryUiState> = _galleryState.asStateFlow()

    private val _lightboxState = MutableStateFlow(LightboxState())
    val lightboxState: StateFlow<LightboxState> = _lightboxState.asStateFlow()

    private val _hostConsoleState = MutableStateFlow(HostConsoleState())
    val hostConsoleState: StateFlow<HostConsoleState> = _hostConsoleState.asStateFlow()

    private val _hubBusy = MutableStateFlow(false)
    val hubBusy: StateFlow<Boolean> = _hubBusy.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _showEventCoverIntro = MutableStateFlow(false)
    val showEventCoverIntro: StateFlow<Boolean> = _showEventCoverIntro.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedPhotoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedPhotoIds: StateFlow<Set<String>> = _selectedPhotoIds.asStateFlow()

    private val _downloadProgress = MutableStateFlow<ExportProgress?>(null)
    val downloadProgress: StateFlow<ExportProgress?> = _downloadProgress.asStateFlow()

    private var shownCoverIntroForEventCode: String? = null

    // Optimistic like deltas so rapid taps feel instantaneous before debounced batch commit
    private val _optimisticLikes = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val likeDebounceJobs = mutableMapOf<String, Job>()

    private var eventObserverJob: Job? = null
    private var guestObserverJob: Job? = null
    private var galleryObserverJob: Job? = null
    private var localShotsJob: Job? = null
    private var lastGalleryCursor: DocumentSnapshot? = null
    private var galleryLimitCount: Long = 30L
    private val fullResMemoryCache = LruCache<String, ByteArray>(12)
    private var lastHubMutationMs: Long = 0L
    private var failedPinAttempts: Int = 0
    private var pinLockoutUntilMs: Long = 0L

    // Combined gallery items merging Firestore page + local unsynced shots (for My Roll) + optimistic likes
    val displayGalleryItems: StateFlow<List<GalleryPhotoItem>> = combine(
        _galleryState,
        _eventLocalShots,
        likedPhotoIds,
        _optimisticLikes
    ) { gallery, localShots, serverLiked, optimistic ->
        val localById = localShots.associateBy { it.photoId }
        val remoteIds = gallery.remotePhotos.map { it.id }.toSet()

        val mappedRemote = gallery.remotePhotos.map { doc ->
            val local = localById[doc.id]
            val serverHasLike = serverLiked.contains(doc.id)
            val optLike = optimistic[doc.id]
            val delta = when {
                optLike == null || optLike == serverHasLike -> 0L
                optLike -> 1L
                else -> -1L
            }
            GalleryPhotoItem(
                photoId = doc.id,
                eventCode = doc.eventCode,
                guestUid = doc.guestUid,
                hostUid = doc.hostUid,
                guestName = doc.guestName,
                preset = doc.resolvedPreset(),
                dateStampText = doc.dateStampText,
                shotNumber = doc.shotNumber.toInt(),
                aspectRatio = doc.aspectRatio.toFloat().coerceIn(0.55f, 1.8f),
                thumbBase64 = doc.thumbBase64,
                localThumbPath = local?.thumbLocalPath,
                localFullPath = local?.fullLocalPath,
                likeCount = (doc.likeCount + delta).coerceAtLeast(0L),
                hiddenByHost = doc.hiddenByHost,
                createdAtMs = doc.createdAt?.toDate()?.time ?: 0L,
                uploadStatus = ShotUploadStatus.UPLOADED
            )
        }

        // Prepend unsynced local shots in My Roll (and All Guests if user just shot offline)
        val pendingLocalItems = localShots
            .filter { it.photoId !in remoteIds && it.status != ShotUploadStatus.UPLOADED }
            .map { entity ->
                GalleryPhotoItem(
                    photoId = entity.photoId,
                    eventCode = entity.eventCode,
                    guestUid = entity.guestUid,
                    hostUid = entity.hostUid,
                    guestName = entity.guestName,
                    preset = FilmPreset.fromRaw(entity.preset),
                    dateStampText = entity.dateStampText,
                    shotNumber = entity.shotNumber,
                    aspectRatio = entity.aspectRatio.coerceIn(0.55f, 1.8f),
                    thumbBase64 = "",
                    localThumbPath = entity.thumbLocalPath,
                    localFullPath = entity.fullLocalPath,
                    likeCount = 0L,
                    hiddenByHost = false,
                    createdAtMs = entity.createdAtMs,
                    uploadStatus = entity.status
                )
            }

        val combined = pendingLocalItems + mappedRemote
        when (gallery.sort) {
            GallerySort.NEWEST -> combined.sortedByDescending { it.createdAtMs }
            GallerySort.MOST_LIKED -> combined.sortedWith(
                compareByDescending<GalleryPhotoItem> { it.likeCount }
                    .thenByDescending { it.createdAtMs }
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    // Effective liked IDs reflecting optimistic taps immediately
    val effectiveLikedIds: StateFlow<Set<String>> = combine(
        likedPhotoIds,
        _optimisticLikes
    ) { serverSet, optMap ->
        val result = serverSet.toMutableSet()
        optMap.forEach { (id, liked) ->
            if (liked) result.add(id) else result.remove(id)
        }
        result.toSet()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptySet()
    )

    // Effective remaining shots factoring in both synced server count and local unsynced queue
    val effectiveShotsTaken: StateFlow<Int> = combine(
        _guestRoll,
        _eventLocalShots
    ) { roll, localShots ->
        val synced = roll?.shotsTaken?.toInt() ?: 0
        val unsyncedCount = localShots.count { it.status != ShotUploadStatus.UPLOADED }
        val maxLocalShot = localShots.maxOfOrNull { it.shotNumber } ?: 0
        maxOf(synced + unsyncedCount, maxLocalShot)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = 0
    )

    init {
        uploadQueueManager.start()
        viewModelScope.launch {
            cloudPreferences.collect { remote ->
                if (remote == null) return@collect
                val remoteTs = remote.updatedAt?.toDate()?.time ?: 1L
                if (remoteTs <= lastAppliedCloudPrefTimestampMs) return@collect
                lastAppliedCloudPrefTimestampMs = remoteTs

                val remotePreset = FilmPreset.fromRaw(remote.defaultPreset)
                val remoteFlash = FlashMode.fromRaw(remote.defaultFlashMode)
                _cameraControls.update { cur ->
                    cur.copy(
                        preset = remotePreset,
                        flashMode = remoteFlash,
                        dateStampEnabled = remote.dateStampEnabled,
                        shutterSoundEnabled = remote.shutterSoundEnabled
                    )
                }
                persistLocalCameraControls(_cameraControls.value)
                if (remote.defaultNickname.isNotBlank()) {
                    _savedNickname.value = remote.defaultNickname.take(30)
                    saveLocalString(KEY_SAVED_NICKNAME, _savedNickname.value)
                }
                if (remote.lastEventCode.isNotBlank()) {
                    cachedLastEventCode = remote.lastEventCode
                    saveLocalString(KEY_LAST_EVENT_CODE, remote.lastEventCode)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        guestWebServer.stop()
        uploadQueueManager.stop()
        prefSyncJob?.cancel()
        eventObserverJob?.cancel()
        guestObserverJob?.cancel()
        galleryObserverJob?.cancel()
        localShotsJob?.cancel()
    }

    fun updateThemeAccentHex(hex: String) {
        currentAccentHex = hex
    }

    fun syncAppearancePreferences(themeConfig: BackgroundThemeConfig, language: AppLanguage) {
        cachedThemeConfig = themeConfig
        cachedLanguage = language
        scheduleCloudPreferenceSync()
    }

    private fun loadLocalCameraControls(): CameraControlsState {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return CameraControlsState(
            preset = FilmPreset.fromRaw(prefs.getString(KEY_CAM_PRESET, FilmPreset.RUBY_NOIR.name)),
            flashMode = FlashMode.fromRaw(prefs.getString(KEY_CAM_FLASH, FlashMode.OFF.name)),
            dateStampEnabled = prefs.getBoolean(KEY_CAM_DATE_STAMP, true),
            shutterSoundEnabled = prefs.getBoolean(KEY_CAM_SOUND, true)
        )
    }

    private fun persistLocalCameraControls(state: CameraControlsState) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CAM_PRESET, state.preset.name)
            .putString(KEY_CAM_FLASH, state.flashMode.name)
            .putBoolean(KEY_CAM_DATE_STAMP, state.dateStampEnabled)
            .putBoolean(KEY_CAM_SOUND, state.shutterSoundEnabled)
            .apply()
    }

    private fun loadSavedNickname(): String {
        val saved = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_NICKNAME, "")
            .orEmpty()
        return saved.ifBlank {
            currentUserDisplayName.substringBefore(" ").take(24).ifBlank { "Guest" }
        }
    }

    private fun loadSavedLastEventCode(): String {
        return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_EVENT_CODE, "")
            .orEmpty()
    }

    private fun saveLocalString(key: String, value: String) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, value)
            .apply()
    }

    private fun scheduleCloudPreferenceSync() {
        prefSyncJob?.cancel()
        prefSyncJob = viewModelScope.launch {
            delay(450L)
            val controls = _cameraControls.value
            val bgBase64 = BackgroundThemePrefs.encodeCustomBackgroundBase64(cachedThemeConfig.customImagePath)
            val doc = UserPreferencesDoc(
                language = cachedLanguage.code,
                themePreset = cachedThemeConfig.preset.name,
                customHue = cachedThemeConfig.customHue.toDouble(),
                useCustomHue = cachedThemeConfig.useCustomHue,
                glowIntensity = cachedThemeConfig.glowIntensity.toDouble(),
                imageVeilAlpha = cachedThemeConfig.imageVeilAlpha.toDouble(),
                customBgBase64 = bgBase64,
                defaultPreset = controls.preset.name,
                defaultFlashMode = controls.flashMode.name,
                dateStampEnabled = controls.dateStampEnabled,
                shutterSoundEnabled = controls.shutterSoundEnabled,
                defaultNickname = _savedNickname.value.take(30),
                lastEventCode = cachedLastEventCode
            )
            lastAppliedCloudPrefTimestampMs = System.currentTimeMillis() + 1500L
            repository.saveUserPreferences(currentUserId, doc)
        }
    }

    fun ensureWebServerStarted() {
        guestWebServer.start()
    }

    fun setPublicWebBaseUrl(url: String) {
        val cleaned = url.trim().trimEnd('/')
        _publicWebBaseUrl.value = cleaned
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PUBLIC_WEB_URL, cleaned)
            .apply()
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun dismissEventCoverIntro() {
        _showEventCoverIntro.value = false
    }

    fun reopenEventCoverIntro() {
        if (!_activeEvent.value?.coverBase64.isNullOrBlank()) {
            _showEventCoverIntro.value = true
        }
    }

    fun createEvent(
        title: String,
        hostNickname: String,
        maxShots: Int,
        revealMode: RevealMode,
        revealDelayHours: Int,
        hostPin: String,
        coverUri: Uri? = null,
        onCreated: () -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (_hubBusy.value || (now - lastHubMutationMs) < 1200L) return
        lastHubMutationMs = now
        viewModelScope.launch {
            _hubBusy.value = true
            try {
                val encodedCover = if (coverUri != null) {
                    FilmProcessor.encodeCoverPhotoBase64(appContext, coverUri).orEmpty()
                } else ""
                val revealAtMs = if (revealMode == RevealMode.SCHEDULED) {
                    System.currentTimeMillis() + revealDelayHours.coerceAtLeast(1) * 3_600_000L
                } else 0L
                val result = repository.createEvent(
                    title = title,
                    hostNickname = hostNickname,
                    maxShotsPerGuest = maxShots,
                    revealMode = revealMode,
                    revealAtEpochMs = revealAtMs,
                    hostPin = hostPin,
                    coverBase64 = encodedCover
                )
                result.fold(
                    onSuccess = { event ->
                        val cleanNick = hostNickname.trim().take(30)
                        if (cleanNick.isNotBlank()) {
                            _savedNickname.value = cleanNick
                            saveLocalString(KEY_SAVED_NICKNAME, cleanNick)
                        }
                        enterEvent(event.eventCode, initialEvent = event, skipMembershipCheck = true)
                        _snackbarMessage.value = "Event ${event.eventCode} ready — share your pass!"
                        onCreated()
                    },
                    onFailure = { err ->
                        _snackbarMessage.value = err.localizedMessage ?: "Failed to create event"
                    }
                )
            } finally {
                _hubBusy.value = false
            }
        }
    }

    fun updateActiveEventCover(coverUri: Uri?) {
        val code = _activeEventCode.value ?: return
        viewModelScope.launch {
            _hostConsoleState.update { it.copy(statusMessage = "Updating event cover…") }
            val encoded = if (coverUri != null) {
                FilmProcessor.encodeCoverPhotoBase64(appContext, coverUri)
            } else ""
            if (coverUri != null && encoded == null) {
                _hostConsoleState.update { it.copy(statusMessage = "Could not process selected cover image") }
                return@launch
            }
            val res = repository.updateEventCover(code, encoded.orEmpty())
            _hostConsoleState.update {
                it.copy(
                    statusMessage = if (res.isSuccess) {
                        if (encoded.isNullOrBlank()) "Event cover removed" else "Event start cover updated!"
                    } else {
                        res.exceptionOrNull()?.localizedMessage ?: "Failed to update cover"
                    }
                )
            }
        }
    }

    fun joinEvent(eventCodeRaw: String, nicknameRaw: String, onJoined: () -> Unit = {}) {
        val now = System.currentTimeMillis()
        if (_hubBusy.value || (now - lastHubMutationMs) < 900L) return
        lastHubMutationMs = now
        viewModelScope.launch {
            _hubBusy.value = true
            try {
                val result = repository.joinEvent(eventCodeRaw, nicknameRaw)
                result.fold(
                    onSuccess = { event ->
                        val cleanNick = nicknameRaw.trim().take(30)
                        if (cleanNick.isNotBlank()) {
                            _savedNickname.value = cleanNick
                            saveLocalString(KEY_SAVED_NICKNAME, cleanNick)
                        }
                        enterEvent(event.eventCode, initialEvent = event, skipMembershipCheck = true)
                        onJoined()
                    },
                    onFailure = { err ->
                        _snackbarMessage.value = err.localizedMessage ?: "Could not join event"
                    }
                )
            } finally {
                _hubBusy.value = false
            }
        }
    }

    fun deleteEventRoll(eventCodeRaw: String, isHost: Boolean) {
        val code = SnapRollRepository.normalizeEventCode(eventCodeRaw)
        if (code.isBlank()) return
        viewModelScope.launch {
            _hubBusy.value = true
            try {
                val result = repository.deleteEventRoll(code, deleteForEveryone = isHost)
                if (result.isSuccess) {
                    withContext(Dispatchers.IO) {
                        val localShots = pendingShotDao.getEventShotsOnce(code, currentUserId)
                        localShots.forEach { shot ->
                            runCatching { File(shot.thumbLocalPath).delete() }
                            runCatching { File(shot.fullLocalPath).delete() }
                        }
                        pendingShotDao.deleteByEventCode(code, currentUserId)
                    }
                    if (cachedLastEventCode == code) {
                        cachedLastEventCode = ""
                        saveLocalString(KEY_LAST_EVENT_CODE, "")
                        scheduleCloudPreferenceSync()
                    }
                    if (_activeEventCode.value == code) {
                        exitEvent()
                    }
                    _snackbarMessage.value = if (isHost) {
                        "Deleted event roll $code"
                    } else {
                        "Removed event roll $code"
                    }
                } else {
                    _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Could not delete event roll"
                }
            } finally {
                _hubBusy.value = false
            }
        }
    }

    fun enterEvent(
        eventCode: String,
        initialEvent: EventDoc? = null,
        skipMembershipCheck: Boolean = false
    ) {
        val code = SnapRollRepository.normalizeEventCode(eventCode)
        _activeEventCode.value = code
        if (initialEvent != null) {
            _activeEvent.value = initialEvent
        }
        cachedLastEventCode = code
        saveLocalString(KEY_LAST_EVENT_CODE, code)
        scheduleCloudPreferenceSync()
        _activeTab.value = ActiveTab.CAMERA
        _hostConsoleState.value = HostConsoleState()
        _lightboxState.value = LightboxState()
        _isSelectionMode.value = false
        _selectedPhotoIds.value = emptySet()
        _showEventCoverIntro.value = false
        shownCoverIntroForEventCode = null
        lastGalleryCursor = null

        if (initialEvent != null && initialEvent.coverBase64.isNotBlank()) {
            shownCoverIntroForEventCode = code
            _showEventCoverIntro.value = true
        }

        eventObserverJob?.cancel()
        eventObserverJob = viewModelScope.launch {
            repository.observeEvent(code)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _snackbarMessage.value = (firestoreError ?: error).message ?: "Event sync interrupted"
                }
                .collect { doc ->
                    _activeEvent.value = doc
                    if (doc != null && doc.coverBase64.isNotBlank() && shownCoverIntroForEventCode != code) {
                        shownCoverIntroForEventCode = code
                        _showEventCoverIntro.value = true
                    }
                }
        }

        guestObserverJob?.cancel()
        guestObserverJob = viewModelScope.launch {
            repository.observeGuestRoll(code, currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                }
                .collect { roll ->
                    _guestRoll.value = roll
                }
        }

        localShotsJob?.cancel()
        localShotsJob = viewModelScope.launch {
            pendingShotDao.observeEventShots(code, currentUserId).collect { shots ->
                _eventLocalShots.value = shots
            }
        }

        galleryLimitCount = 30L
        if (!skipMembershipCheck) {
            viewModelScope.launch {
                repository.ensureGuestMembership(code, _savedNickname.value)
            }
        }

        guestWebServer.start()
        startGalleryObserver()
    }

    fun exitEvent() {
        guestWebServer.stop()
        eventObserverJob?.cancel()
        guestObserverJob?.cancel()
        galleryObserverJob?.cancel()
        localShotsJob?.cancel()
        _activeEventCode.value = null
        _activeEvent.value = null
        _guestRoll.value = null
        _eventLocalShots.value = emptyList()
        _galleryState.value = GalleryUiState()
        _lightboxState.value = LightboxState()
        _hostConsoleState.value = HostConsoleState()
        _isSelectionMode.value = false
        _selectedPhotoIds.value = emptySet()
        _showEventCoverIntro.value = false
        shownCoverIntroForEventCode = null
        lastGalleryCursor = null
        galleryLimitCount = 30L
    }

    fun selectTab(tab: ActiveTab) {
        _activeTab.value = tab
        if (tab == ActiveTab.GALLERY) {
            refreshGallery()
        }
    }

    // --- Camera Controls ---
    fun selectPreset(preset: FilmPreset) {
        _cameraControls.update { it.copy(preset = preset) }
        persistLocalCameraControls(_cameraControls.value)
        scheduleCloudPreferenceSync()
    }

    fun cycleFlashMode() {
        _cameraControls.update { state ->
            val next = when (state.flashMode) {
                FlashMode.OFF -> FlashMode.HARDWARE
                FlashMode.HARDWARE -> FlashMode.SCREEN_FLASH
                FlashMode.SCREEN_FLASH -> FlashMode.OFF
            }
            state.copy(flashMode = next)
        }
        persistLocalCameraControls(_cameraControls.value)
        scheduleCloudPreferenceSync()
    }

    fun toggleDateStamp() {
        _cameraControls.update { it.copy(dateStampEnabled = !it.dateStampEnabled) }
        persistLocalCameraControls(_cameraControls.value)
        scheduleCloudPreferenceSync()
    }

    fun toggleShutterSound() {
        _cameraControls.update { it.copy(shutterSoundEnabled = !it.shutterSoundEnabled) }
        persistLocalCameraControls(_cameraControls.value)
        scheduleCloudPreferenceSync()
    }

    fun flipCamera() {
        _cameraControls.update { state ->
            val nextFacing = if (state.lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            val adjustedFlash = if (nextFacing == CameraSelector.LENS_FACING_FRONT && state.flashMode == FlashMode.HARDWARE) {
                FlashMode.SCREEN_FLASH
            } else state.flashMode
            state.copy(lensFacing = nextFacing, flashMode = adjustedFlash)
        }
    }

    fun setCapturing(capturing: Boolean) {
        _cameraControls.update { it.copy(isCapturing = capturing) }
    }

    fun processAndQueueShot(rawImageFile: File) {
        val event = _activeEvent.value ?: run {
            rawImageFile.delete()
            setCapturing(false)
            return
        }
        val roll = _guestRoll.value
        val maxShots = (roll?.maxShots ?: event.maxShotsPerGuest).toInt().coerceIn(1, 100)
        val nextShotNum = effectiveShotsTaken.value + 1
        if (nextShotNum > maxShots) {
            rawImageFile.delete()
            setCapturing(false)
            _snackbarMessage.value = "Your film roll is complete ($maxShots/$maxShots)"
            return
        }

        val controls = _cameraControls.value
        val guestName = roll?.nickname?.ifBlank { currentUserDisplayName } ?: currentUserDisplayName.ifBlank { "Guest" }
        val photoId = SnapRollRepository.generateSortablePhotoId()

        viewModelScope.launch {
            try {
                val processed = FilmProcessor.processCapturedImage(
                    context = appContext,
                    rawFile = rawImageFile,
                    photoId = photoId,
                    preset = controls.preset,
                    includeDateStamp = controls.dateStampEnabled,
                    mirrorHorizontally = controls.lensFacing == CameraSelector.LENS_FACING_FRONT
                )

                val entity = PendingShotEntity(
                    photoId = photoId,
                    eventCode = event.eventCode,
                    guestUid = currentUserId,
                    hostUid = event.hostUid,
                    guestName = guestName.take(30),
                    preset = controls.preset.name,
                    dateStampText = processed.dateStampText,
                    shotNumber = nextShotNum,
                    aspectRatio = processed.aspectRatio,
                    width = processed.width,
                    height = processed.height,
                    thumbLocalPath = processed.thumbLocalPath,
                    fullLocalPath = processed.fullLocalPath,
                    status = ShotUploadStatus.PENDING,
                    createdAtMs = System.currentTimeMillis()
                )
                uploadQueueManager.enqueueAndSync(entity)
                _cameraControls.update {
                    it.copy(
                        isCapturing = false,
                        lastCapturedThumbPath = processed.thumbLocalPath
                    )
                }
                if (event.isCurrentlyDeveloping()) {
                    _snackbarMessage.value = "Frame #$nextShotNum sealed for darkroom reveal"
                } else {
                    _snackbarMessage.value = "Frame #$nextShotNum captured & queued"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Film processing failed", e)
                rawImageFile.delete()
                _cameraControls.update { it.copy(isCapturing = false) }
                _snackbarMessage.value = "Film processing error: ${e.localizedMessage ?: "Retry shot"}"
            }
        }
    }

    fun retryOfflineUploadsNow() {
        uploadQueueManager.triggerImmediateSync()
        _snackbarMessage.value = "Retrying queued film uploads…"
    }

    fun discardFailedShot(photoId: String) {
        uploadQueueManager.discardShot(photoId)
        _snackbarMessage.value = "Removed item from upload queue"
    }

    // --- Google Drive Permanent Cloud Backup & Drive-to-Web Upload ---
    fun setDriveAccessToken(token: String?) {
        val clean = token?.trim()?.takeIf { it.isNotBlank() }
        driveAccessToken = clean
        _driveCloudState.update {
            it.copy(
                isConnected = clean != null,
                statusMessage = if (clean != null) "Google Drive connected for permanent cloud backup" else null
            )
        }
        if (clean != null) {
            _snackbarMessage.value = "Google Drive connected!"
            loadDriveImages()
        }
    }

    fun setDriveAutoBackup(enabled: Boolean) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DRIVE_AUTO_BACKUP, enabled)
            .apply()
        _driveCloudState.update { it.copy(autoBackupEnabled = enabled) }
    }

    private suspend fun getOrEnsureDriveFolder(token: String, eventCode: String, eventTitle: String): Pair<String, String>? {
        driveFolderIdCache[eventCode]?.let { return it }
        val res = GoogleDriveService.ensureEventFolder(token, eventTitle, eventCode)
        val folder = res.getOrNull() ?: return null
        val pair = folder.folderId to folder.webViewLink
        driveFolderIdCache[eventCode] = pair
        _driveCloudState.update { it.copy(lastFolderUrl = folder.webViewLink) }
        return pair
    }

    private suspend fun autoBackupShotToDriveIfEnabled(shot: PendingShotEntity, fullBytes: ByteArray) {
        val token = driveAccessToken ?: return
        if (!_driveCloudState.value.autoBackupEnabled) return
        val eventTitle = _activeEvent.value?.takeIf { it.eventCode == shot.eventCode }?.title ?: "SnapRoll Event"
        val folder = getOrEnsureDriveFolder(token, shot.eventCode, eventTitle) ?: return
        val fileName = "SnapRoll_${shot.eventCode}_shot${shot.shotNumber}_${shot.photoId.takeLast(6)}.jpg"
        val uploadRes = GoogleDriveService.uploadPhoto(token, fullBytes, fileName, folder.first)
        if (uploadRes.isFailure) {
            val err = uploadRes.exceptionOrNull()
            if (err is DriveApiException && err.statusCode == 401) {
                driveAccessToken = null
                _driveCloudState.update {
                    it.copy(isConnected = false, statusMessage = "Google Drive session expired — reconnect to continue backup")
                }
            }
        }
    }

    fun backupEventRollToDrive() {
        val token = driveAccessToken
        val event = _activeEvent.value
        if (token.isNullOrBlank()) {
            _driveCloudState.update { it.copy(statusMessage = "Tap Connect Google Drive first") }
            return
        }
        if (event == null) {
            _driveCloudState.update { it.copy(statusMessage = "Open an event roll to back up") }
            return
        }
        val items = displayGalleryItems.value
        if (items.isEmpty()) {
            _driveCloudState.update { it.copy(statusMessage = "No photos in this roll yet to back up") }
            return
        }

        viewModelScope.launch {
            _driveCloudState.update {
                it.copy(
                    backupProgress = ExportProgress(0, items.size, "Preparing SnapRoll Drive folder…"),
                    statusMessage = null
                )
            }
            val folderRes = GoogleDriveService.ensureEventFolder(token, event.title, event.eventCode)
            val folder = folderRes.getOrElse { err ->
                if (err is DriveApiException && err.statusCode == 401) {
                    driveAccessToken = null
                    _driveCloudState.update {
                        it.copy(isConnected = false, backupProgress = null, statusMessage = err.message)
                    }
                } else {
                    _driveCloudState.update {
                        it.copy(backupProgress = null, statusMessage = err.localizedMessage ?: "Drive folder setup failed")
                    }
                }
                return@launch
            }
            driveFolderIdCache[event.eventCode] = folder.folderId to folder.webViewLink

            var uploaded = 0
            var failed = 0
            for ((idx, item) in items.withIndex()) {
                _driveCloudState.update {
                    it.copy(
                        backupProgress = ExportProgress(
                            idx,
                            items.size,
                            "Backing up #${item.shotNumber} (${idx + 1}/${items.size})…"
                        )
                    )
                }
                val bytes = resolveFullBytesForItem(item)
                if (bytes == null || bytes.isEmpty()) {
                    failed++
                    continue
                }
                val fileName = "SnapRoll_${event.eventCode}_shot${item.shotNumber}_${item.photoId.takeLast(6)}.jpg"
                val upRes = GoogleDriveService.uploadPhoto(token, bytes, fileName, folder.folderId)
                if (upRes.isSuccess) {
                    uploaded++
                } else {
                    failed++
                    val err = upRes.exceptionOrNull()
                    if (err is DriveApiException && err.statusCode == 401) {
                        driveAccessToken = null
                        _driveCloudState.update {
                            it.copy(isConnected = false, backupProgress = null, statusMessage = err.message)
                        }
                        return@launch
                    }
                }
            }

            _driveCloudState.update {
                it.copy(
                    backupProgress = null,
                    lastFolderUrl = folder.webViewLink,
                    statusMessage = if (failed == 0) {
                        "Saved $uploaded photos permanently to Google Drive!"
                    } else {
                        "Saved $uploaded photos to Drive ($failed skipped)"
                    }
                )
            }
            _snackbarMessage.value = "Backed up $uploaded photos to Google Drive"
            loadDriveImages()
        }
    }

    fun loadDriveImages() {
        val token = driveAccessToken ?: return
        viewModelScope.launch {
            _driveCloudState.update { it.copy(isLoadingImages = true) }
            val res = GoogleDriveService.listDriveImages(token, limit = 40)
            res.fold(
                onSuccess = { list ->
                    _driveCloudState.update {
                        it.copy(driveImages = list, isLoadingImages = false)
                    }
                },
                onFailure = { err ->
                    val expired = err is DriveApiException && err.statusCode == 401
                    if (expired) driveAccessToken = null
                    _driveCloudState.update {
                        it.copy(
                            isConnected = if (expired) false else it.isConnected,
                            isLoadingImages = false,
                            statusMessage = err.localizedMessage ?: "Could not load Google Drive photos"
                        )
                    }
                }
            )
        }
    }

    fun importDrivePhotoToEvent(file: DriveImageItem) {
        val token = driveAccessToken ?: run {
            _driveCloudState.update { it.copy(statusMessage = "Connect Google Drive first") }
            return
        }
        val event = _activeEvent.value ?: run {
            _driveCloudState.update { it.copy(statusMessage = "Open an event roll first") }
            return
        }
        val roll = _guestRoll.value
        val maxShots = (roll?.maxShots ?: event.maxShotsPerGuest).toInt().coerceIn(1, 100)
        val nextShotNum = (effectiveShotsTaken.value + 1).coerceAtMost(maxShots)
        val guestName = roll?.nickname?.ifBlank { currentUserDisplayName } ?: currentUserDisplayName.ifBlank { "Guest" }
        val photoId = SnapRollRepository.generateSortablePhotoId()

        viewModelScope.launch {
            _driveCloudState.update { it.copy(importingFileId = file.id, statusMessage = "Downloading ${file.name} from Drive…") }
            val dlRes = GoogleDriveService.downloadDriveImage(token, file.id)
            val bytes = dlRes.getOrElse { err ->
                val expired = err is DriveApiException && err.statusCode == 401
                if (expired) driveAccessToken = null
                _driveCloudState.update {
                    it.copy(
                        isConnected = if (expired) false else it.isConnected,
                        importingFileId = null,
                        statusMessage = err.localizedMessage ?: "Failed to download from Google Drive"
                    )
                }
                return@launch
            }

            try {
                val tempFile = withContext(Dispatchers.IO) {
                    File(appContext.cacheDir, "drive_import_${System.currentTimeMillis()}.jpg").apply {
                        writeBytes(bytes)
                    }
                }
                val processed = FilmProcessor.processCapturedImage(
                    context = appContext,
                    rawFile = tempFile,
                    photoId = photoId,
                    preset = FilmPreset.NO_FILTER,
                    includeDateStamp = false,
                    mirrorHorizontally = false
                )
                val entity = PendingShotEntity(
                    photoId = photoId,
                    eventCode = event.eventCode,
                    guestUid = currentUserId,
                    hostUid = event.hostUid,
                    guestName = guestName.take(30),
                    preset = FilmPreset.NO_FILTER.name,
                    dateStampText = processed.dateStampText,
                    shotNumber = nextShotNum,
                    aspectRatio = processed.aspectRatio,
                    width = processed.width,
                    height = processed.height,
                    thumbLocalPath = processed.thumbLocalPath,
                    fullLocalPath = processed.fullLocalPath,
                    status = ShotUploadStatus.PENDING,
                    createdAtMs = System.currentTimeMillis()
                )
                uploadQueueManager.enqueueAndSync(entity)
                _driveCloudState.update {
                    it.copy(
                        importingFileId = null,
                        statusMessage = "Uploaded \"${file.name}\" to the shared web event roll!"
                    )
                }
                _snackbarMessage.value = "Uploaded Drive photo to web gallery!"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _driveCloudState.update {
                    it.copy(
                        importingFileId = null,
                        statusMessage = e.localizedMessage ?: "Could not import Drive photo"
                    )
                }
            }
        }
    }

    // --- Shared Event Gallery (Real-Time Firestore Stream) ---
    fun setGalleryFilter(filter: GalleryFilter) {
        if (_galleryState.value.filter == filter) return
        _galleryState.update { it.copy(filter = filter) }
        galleryLimitCount = 30L
        startGalleryObserver()
    }

    fun setGallerySort(sort: GallerySort) {
        _galleryState.update { it.copy(sort = sort) }
    }

    private fun startGalleryObserver() {
        val code = _activeEventCode.value ?: return
        val filter = _galleryState.value.filter
        val limitNow = galleryLimitCount

        galleryObserverJob?.cancel()
        galleryObserverJob = viewModelScope.launch {
            _galleryState.update {
                it.copy(
                    isLoadingFirstPage = it.remotePhotos.isEmpty(),
                    errorMessage = null
                )
            }
            repository.observeGalleryPhotos(
                eventCode = code,
                onlyMyRoll = filter == GalleryFilter.MY_ROLL,
                limitCount = limitNow
            )
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _galleryState.update {
                        it.copy(
                            isLoadingFirstPage = false,
                            isLoadingMore = false,
                            errorMessage = (firestoreError ?: error).localizedMessage ?: "Failed to load shared gallery"
                        )
                    }
                }
                .collect { page ->
                    lastGalleryCursor = page.lastSnapshot
                    _galleryState.update {
                        it.copy(
                            remotePhotos = page.photos,
                            isLoadingFirstPage = false,
                            isLoadingMore = false,
                            hasMore = page.hasMore,
                            errorMessage = null
                        )
                    }
                }
        }
    }

    fun refreshGallery() {
        if (_activeEventCode.value == null) return
        startGalleryObserver()
    }

    fun loadMoreGallery() {
        val current = _galleryState.value
        if (current.isLoadingMore || current.isLoadingFirstPage || !current.hasMore) return
        galleryLimitCount = (galleryLimitCount + 20L).coerceAtMost(200L)
        _galleryState.update { it.copy(isLoadingMore = true) }
        startGalleryObserver()
    }

    fun toggleLikePhoto(item: GalleryPhotoItem) {
        if (item.uploadStatus != ShotUploadStatus.UPLOADED) {
            _snackbarMessage.value = "Photo is still syncing to the event gallery"
            return
        }
        val currentlyLiked = effectiveLikedIds.value.contains(item.photoId)
        val targetLiked = !currentlyLiked
        _optimisticLikes.update { it + (item.photoId to targetLiked) }

        likeDebounceJobs[item.photoId]?.cancel()
        likeDebounceJobs[item.photoId] = viewModelScope.launch {
            delay(320L)
            val result = repository.toggleLike(item.eventCode, item.photoId, targetLiked)
            if (result.isFailure) {
                // Revert optimistic state on failure
                _optimisticLikes.update { it - item.photoId }
                _snackbarMessage.value = "Could not sync reaction"
            } else {
                // Sync local remotePhotos likeCount to match committed state cleanly
                _galleryState.update { state ->
                    val updated = state.remotePhotos.map { doc ->
                        if (doc.id == item.photoId) {
                            val newCount = (doc.likeCount + if (targetLiked) 1L else -1L).coerceAtLeast(0L)
                            doc.copy(likeCount = newCount)
                        } else doc
                    }
                    state.copy(remotePhotos = updated)
                }
                _optimisticLikes.update { it - item.photoId }
            }
        }
    }

    // --- Lightbox On-Demand Full-Res ---
    fun openLightbox(item: GalleryPhotoItem) {
        val memHit = fullResMemoryCache.get(item.photoId)
        _lightboxState.value = LightboxState(
            item = item,
            fullImageBytes = memHit,
            isLoadingFullRes = memHit == null
        )
        viewModelScope.launch {
            if (memHit != null) {
                PhotoBitmapCache.decodeFullImage(PhotoBitmapCache.fullKey(item.photoId, memHit.size), memHit)
                prefetchAdjacentFullRes(item)
                return@launch
            }

            // 1. Check local captured file or persistent full-res disk cache first
            val localBytes = withContext(Dispatchers.IO) {
                item.localFullPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) f.readBytes() else null
                } ?: pendingShotDao.getByPhotoId(item.photoId)?.fullLocalPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) f.readBytes() else null
                }
            } ?: PhotoBitmapCache.readDiskFullBytes(appContext, item.photoId)

            if (localBytes != null) {
                fullResMemoryCache.put(item.photoId, localBytes)
                PhotoBitmapCache.decodeFullImage(PhotoBitmapCache.fullKey(item.photoId, localBytes.size), localBytes)
                if (_lightboxState.value.item?.photoId == item.photoId) {
                    _lightboxState.update { it.copy(fullImageBytes = localBytes, isLoadingFullRes = false) }
                }
                prefetchAdjacentFullRes(item)
                return@launch
            }

            // 2. Fetch on-demand full-res payload from Firestore
            val res = repository.fetchFullResBase64(item.eventCode, item.photoId)
            res.fold(
                onSuccess = { b64 ->
                    val bytes = withContext(Dispatchers.Default) { Base64.decode(b64, Base64.DEFAULT) }
                    fullResMemoryCache.put(item.photoId, bytes)
                    PhotoBitmapCache.decodeFullImage(PhotoBitmapCache.fullKey(item.photoId, bytes.size), bytes)
                    launch { PhotoBitmapCache.writeDiskFullBytes(appContext, item.photoId, bytes) }
                    if (_lightboxState.value.item?.photoId == item.photoId) {
                        _lightboxState.update { it.copy(fullImageBytes = bytes, isLoadingFullRes = false) }
                    }
                    prefetchAdjacentFullRes(item)
                },
                onFailure = { err ->
                    val thumbFallback = if (item.thumbBase64.isNotBlank()) {
                        withContext(Dispatchers.Default) { Base64.decode(item.thumbBase64, Base64.DEFAULT) }
                    } else null
                    if (_lightboxState.value.item?.photoId == item.photoId) {
                        _lightboxState.update {
                            it.copy(
                                fullImageBytes = thumbFallback,
                                isLoadingFullRes = false,
                                errorMessage = err.localizedMessage
                            )
                        }
                    }
                }
            )
        }
    }

    private fun prefetchAdjacentFullRes(current: GalleryPhotoItem) {
        val list = displayGalleryItems.value
        val idx = list.indexOfFirst { it.photoId == current.photoId }
        if (idx < 0) return
        val neighbors = listOfNotNull(list.getOrNull(idx + 1), list.getOrNull(idx - 1))
        for (neighbor in neighbors) {
            if (fullResMemoryCache.get(neighbor.photoId) != null || !neighbor.localFullPath.isNullOrBlank()) continue
            viewModelScope.launch(Dispatchers.IO) {
                val diskHit = PhotoBitmapCache.readDiskFullBytes(appContext, neighbor.photoId)
                if (diskHit != null) {
                    fullResMemoryCache.put(neighbor.photoId, diskHit)
                    return@launch
                }
                repository.fetchFullResBase64(neighbor.eventCode, neighbor.photoId).onSuccess { b64 ->
                    val bytes = withContext(Dispatchers.Default) { Base64.decode(b64, Base64.DEFAULT) }
                    fullResMemoryCache.put(neighbor.photoId, bytes)
                    PhotoBitmapCache.writeDiskFullBytes(appContext, neighbor.photoId, bytes)
                }
            }
        }
    }

    fun closeLightbox() {
        _lightboxState.value = LightboxState()
    }

    fun saveCurrentLightboxPhotoToGallery() {
        val state = _lightboxState.value
        val item = state.item ?: return
        val bytes = state.fullImageBytes ?: return
        viewModelScope.launch {
            _lightboxState.update { it.copy(isSavingToGallery = true) }
            val fileName = "SnapRoll_${item.eventCode}_shot${item.shotNumber}_${item.photoId.takeLast(6)}.jpg"
            val result = ExportManager.saveJpegToGallery(
                context = appContext,
                jpegBytes = bytes,
                fileName = fileName,
                albumSubfolder = item.eventCode,
                showNotification = true
            )
            _lightboxState.update { it.copy(isSavingToGallery = false) }
            _snackbarMessage.value = if (result.isSuccess) {
                "Saved to Gallery (Pictures/SnapRoll/${item.eventCode})"
            } else {
                "Could not save photo: ${result.exceptionOrNull()?.localizedMessage}"
            }
        }
    }

    // --- Multi-Photo Selection & Selective Download ---
    fun toggleSelectionMode(forceEnabled: Boolean? = null) {
        val next = forceEnabled ?: !_isSelectionMode.value
        _isSelectionMode.value = next
        if (!next) {
            _selectedPhotoIds.value = emptySet()
        }
    }

    fun togglePhotoSelected(photoId: String) {
        if (!_isSelectionMode.value) {
            _isSelectionMode.value = true
        }
        _selectedPhotoIds.update { set ->
            if (photoId in set) set - photoId else set + photoId
        }
    }

    fun selectAllVisiblePhotos() {
        val allIds = displayGalleryItems.value.map { it.photoId }.toSet()
        _isSelectionMode.value = true
        _selectedPhotoIds.value = allIds
    }

    fun clearPhotoSelection() {
        _selectedPhotoIds.value = emptySet()
    }

    fun downloadSelectedPhotosToGallery() {
        val code = _activeEventCode.value ?: return
        val selectedIds = _selectedPhotoIds.value
        val chosen = displayGalleryItems.value.filter { it.photoId in selectedIds }
        if (chosen.isEmpty()) {
            _snackbarMessage.value = "Select one or more photos to download"
            return
        }
        viewModelScope.launch {
            _downloadProgress.value = ExportProgress(0, chosen.size, "Starting download…")
            val res = ExportManager.saveSelectedPhotosToGallery(
                context = appContext,
                eventCode = code,
                items = chosen,
                resolveFullBytes = { item -> resolveFullBytesForItem(item) },
                onProgress = { progress -> _downloadProgress.value = progress }
            )
            _downloadProgress.value = null
            _isSelectionMode.value = false
            _selectedPhotoIds.value = emptySet()
            _snackbarMessage.value = res.fold(
                onSuccess = { count -> "Downloaded $count photos to Gallery (Pictures/SnapRoll/$code)" },
                onFailure = { err -> err.localizedMessage ?: "Download failed" }
            )
        }
    }

    fun exportSelectedPhotosToZip(destinationUri: Uri) {
        val selectedIds = _selectedPhotoIds.value
        val chosen = displayGalleryItems.value.filter { it.photoId in selectedIds }
        if (chosen.isEmpty()) {
            _snackbarMessage.value = "Select one or more photos to export"
            return
        }
        viewModelScope.launch {
            _downloadProgress.value = ExportProgress(0, chosen.size, "Preparing ZIP…")
            val res = ExportManager.exportSelectedPhotosToZip(
                context = appContext,
                destinationUri = destinationUri,
                items = chosen,
                resolveFullBytes = { item -> resolveFullBytesForItem(item) },
                onProgress = { progress -> _downloadProgress.value = progress }
            )
            _downloadProgress.value = null
            _isSelectionMode.value = false
            _selectedPhotoIds.value = emptySet()
            _snackbarMessage.value = res.fold(
                onSuccess = { count -> "Exported $count selected photos to ZIP!" },
                onFailure = { err -> err.localizedMessage ?: "ZIP export failed" }
            )
        }
    }

    private suspend fun resolveFullBytesForItem(item: GalleryPhotoItem): ByteArray? {
        fullResMemoryCache.get(item.photoId)?.let { return it }
        val local = withContext(Dispatchers.IO) {
            item.localFullPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readBytes() else null
            } ?: pendingShotDao.getByPhotoId(item.photoId)?.fullLocalPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readBytes() else null
            }
        }
        if (local != null) return local
        val remote = repository.fetchFullResBase64(item.eventCode, item.photoId).getOrNull() ?: return null
        return withContext(Dispatchers.Default) { Base64.decode(remote, Base64.DEFAULT) }
    }

    // --- Host Moderation & Bulk Export ---
    fun openHostConsole() {
        val event = _activeEvent.value ?: return
        val isHost = event.hostUid == currentUserId
        if (!isHost) {
            _snackbarMessage.value = "Only the event host can access moderation & export"
            return
        }
        val needsPin = event.hostPinHash.isNotBlank() && !_hostConsoleState.value.isPinUnlocked
        _hostConsoleState.update {
            it.copy(
                isOpen = true,
                isPinUnlocked = !needsPin,
                statusMessage = null
            )
        }
        if (!needsPin) {
            loadHostModerationData()
        }
    }

    fun closeHostConsole() {
        _hostConsoleState.update { it.copy(isOpen = false, statusMessage = null) }
    }

    fun verifyHostPin(pinInput: String) {
        val event = _activeEvent.value ?: return
        val now = System.currentTimeMillis()
        if (now < pinLockoutUntilMs) {
            val waitSec = ((pinLockoutUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
            _hostConsoleState.update {
                it.copy(
                    pinLockoutUntilMs = pinLockoutUntilMs,
                    statusMessage = "Too many incorrect PIN attempts. Try again in ${waitSec}s."
                )
            }
            return
        }
        val candidateHash = SnapRollRepository.sha256Hex(pinInput.trim())
        if (candidateHash == event.hostPinHash) {
            failedPinAttempts = 0
            pinLockoutUntilMs = 0L
            _hostConsoleState.update { it.copy(isPinUnlocked = true, pinLockoutUntilMs = 0L, statusMessage = null) }
            loadHostModerationData()
        } else {
            failedPinAttempts++
            if (failedPinAttempts >= MAX_PIN_ATTEMPTS) {
                pinLockoutUntilMs = now + PIN_LOCKOUT_MS
                failedPinAttempts = 0
                _hostConsoleState.update {
                    it.copy(
                        pinLockoutUntilMs = pinLockoutUntilMs,
                        statusMessage = "Too many incorrect PIN attempts. Locked for 30s."
                    )
                }
            } else {
                val left = MAX_PIN_ATTEMPTS - failedPinAttempts
                _hostConsoleState.update {
                    it.copy(statusMessage = "Incorrect Host PIN ($left attempts left)")
                }
            }
        }
    }

    fun loadHostModerationData() {
        val code = _activeEventCode.value ?: return
        viewModelScope.launch {
            _hostConsoleState.update { it.copy(isLoadingModeration = true) }
            val photosRes = repository.fetchGalleryPage(
                eventCode = code,
                onlyMyRoll = false,
                hostModerationAll = true,
                pageSize = 60L,
                cursor = null
            )
            val guestsRes = repository.fetchHostGuestCount(code)
            val totalPhotosRes = repository.fetchHostPhotoCount(code)
            val loadedPhotos = photosRes.getOrNull()?.photos
            _hostConsoleState.update { state ->
                val resolvedPhotos = loadedPhotos ?: state.moderationPhotos
                val resolvedTotal = maxOf(
                    totalPhotosRes.getOrNull() ?: 0L,
                    resolvedPhotos.size.toLong()
                )
                state.copy(
                    moderationPhotos = resolvedPhotos,
                    guestCount = guestsRes.getOrNull() ?: state.guestCount,
                    totalPhotosCount = resolvedTotal,
                    isLoadingModeration = false
                )
            }
        }
    }

    fun togglePhotoHiddenByHost(photo: EventPhotoDoc) {
        val code = _activeEventCode.value ?: return
        val nextHidden = !photo.hiddenByHost
        viewModelScope.launch {
            val result = repository.setPhotoHiddenByHost(code, photo.id, nextHidden)
            if (result.isSuccess) {
                _hostConsoleState.update { state ->
                    state.copy(
                        moderationPhotos = state.moderationPhotos.map {
                            if (it.id == photo.id) it.copy(
                                hiddenByHost = nextHidden,
                                feedKey = if (nextHidden) "${code}_HIDDEN" else "${code}_VISIBLE"
                            ) else it
                        },
                        statusMessage = if (nextHidden) "Frame hidden from shared gallery" else "Frame restored to shared gallery"
                    )
                }
                refreshGallery()
            } else {
                _hostConsoleState.update {
                    it.copy(statusMessage = result.exceptionOrNull()?.localizedMessage ?: "Moderation update failed")
                }
            }
        }
    }

    fun updateEventRevealMode(revealMode: RevealMode, delayHoursFromNow: Int = 2) {
        val code = _activeEventCode.value ?: return
        val revealAtMs = if (revealMode == RevealMode.SCHEDULED) {
            System.currentTimeMillis() + delayHoursFromNow.coerceAtLeast(1) * 3_600_000L
        } else 0L
        viewModelScope.launch {
            val res = repository.updateRevealSettings(code, revealMode, revealAtMs)
            _hostConsoleState.update {
                it.copy(
                    statusMessage = if (res.isSuccess) {
                        if (revealMode == RevealMode.INSTANT) "Film developed — gallery unlocked for all guests!"
                        else "Darkroom countdown set for +${delayHoursFromNow}h"
                    } else {
                        res.exceptionOrNull()?.localizedMessage ?: "Failed to update reveal setting"
                    }
                )
            }
        }
    }

    fun exportAllPhotosToZip(destinationUri: Uri) {
        val code = _activeEventCode.value ?: return
        viewModelScope.launch {
            _hostConsoleState.update {
                it.copy(
                    exportProgress = ExportProgress(0, 1, "Fetching event roll manifest…"),
                    statusMessage = null
                )
            }
            val listRes = repository.fetchAllVisiblePhotosForExport(code)
            val photos = listRes.getOrElse { err ->
                _hostConsoleState.update {
                    it.copy(
                        exportProgress = null,
                        statusMessage = err.localizedMessage ?: "Could not list event photos"
                    )
                }
                return@launch
            }
            val zipRes = ExportManager.exportEventZipToUri(
                context = appContext,
                destinationUri = destinationUri,
                photos = photos,
                resolveFullBytes = { photo -> resolveFullBytesForExport(photo) },
                onProgress = { progress ->
                    _hostConsoleState.update { it.copy(exportProgress = progress) }
                }
            )
            _hostConsoleState.update {
                it.copy(
                    exportProgress = null,
                    statusMessage = zipRes.fold(
                        onSuccess = { count -> "Exported $count full-res photos to ZIP bundle!" },
                        onFailure = { err -> err.localizedMessage ?: "ZIP export failed" }
                    )
                )
            }
        }
    }

    fun saveAllEventPhotosToGallery() {
        val code = _activeEventCode.value ?: return
        viewModelScope.launch {
            _hostConsoleState.update {
                it.copy(
                    exportProgress = ExportProgress(0, 1, "Preparing event roll…"),
                    statusMessage = null
                )
            }
            val listRes = repository.fetchAllVisiblePhotosForExport(code)
            val photos = listRes.getOrElse { err ->
                _hostConsoleState.update {
                    it.copy(
                        exportProgress = null,
                        statusMessage = err.localizedMessage ?: "Could not fetch photos"
                    )
                }
                return@launch
            }
            val saveRes = ExportManager.saveAllEventPhotosToGallery(
                context = appContext,
                eventCode = code,
                photos = photos,
                resolveFullBytes = { photo -> resolveFullBytesForExport(photo) },
                onProgress = { progress ->
                    _hostConsoleState.update { it.copy(exportProgress = progress) }
                }
            )
            _hostConsoleState.update {
                it.copy(
                    exportProgress = null,
                    statusMessage = saveRes.fold(
                        onSuccess = { count -> "Saved $count photos to Gallery (Pictures/SnapRoll/$code)" },
                        onFailure = { err -> err.localizedMessage ?: "Gallery export failed" }
                    )
                )
            }
        }
    }

    private suspend fun resolveFullBytesForExport(photo: EventPhotoDoc): ByteArray? {
        fullResMemoryCache.get(photo.id)?.let { return it }
        val local = withContext(Dispatchers.IO) {
            pendingShotDao.getByPhotoId(photo.id)?.fullLocalPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readBytes() else null
            }
        }
        if (local != null) return local
        val remote = repository.fetchFullResBase64(photo.eventCode, photo.id).getOrNull() ?: return null
        return withContext(Dispatchers.Default) { Base64.decode(remote, Base64.DEFAULT) }
    }

    private companion object {
        const val TAG = "SnapRollVM"
        const val PREFS_NAME = "snaproll_settings"
        const val KEY_PUBLIC_WEB_URL = "public_web_base_url"
        const val KEY_CAM_PRESET = "pref_cam_preset"
        const val KEY_CAM_FLASH = "pref_cam_flash"
        const val KEY_CAM_DATE_STAMP = "pref_cam_date_stamp"
        const val KEY_CAM_SOUND = "pref_cam_sound"
        const val KEY_SAVED_NICKNAME = "pref_saved_nickname"
        const val KEY_LAST_EVENT_CODE = "pref_last_event_code"
        const val KEY_DRIVE_AUTO_BACKUP = "pref_drive_auto_backup"
        const val DEFAULT_PUBLIC_WEB_URL = "https://snaproll-five.vercel.app"
        const val MAX_PIN_ATTEMPTS = 5
        const val PIN_LOCKOUT_MS = 30_000L
    }
}
