package com.example

import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.GeminiDarkroomViewModel
import com.example.ai.configureAppCheck
import com.example.auth.findActivity
import com.example.auth.signOutUser
import com.example.data.local.SnapRollLocalDatabase
import com.example.data.remote.GoogleDriveService
import com.example.data.remote.SnapRollRepository
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguagePrefs
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CameraViewfinderScreen
import com.example.ui.screens.EventHubScreen
import com.example.ui.screens.EventPassQrDialog
import com.example.ui.screens.FullscreenLightboxOverlay
import com.example.ui.screens.GeminiStudioBottomSheet
import com.example.ui.screens.GoogleDriveCloudSheet
import com.example.ui.screens.HostConsoleBottomSheet
import com.example.ui.screens.SharedGalleryScreen
import com.example.ui.screens.ThemeAndLanguageSheet
import com.example.ui.theme.BackgroundThemeConfig
import com.example.ui.theme.BackgroundThemePrefs
import com.example.ui.theme.BackgroundThemePreset
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.PureFrost
import com.example.ui.theme.SnapRollTheme
import com.example.viewmodel.ActiveTab
import com.example.viewmodel.SnapRollViewModel
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE setContent, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            val context = LocalContext.current
            var backgroundTheme by remember { mutableStateOf(BackgroundThemePrefs.load(context)) }
            var appLanguage by remember { mutableStateOf(LanguagePrefs.load(context)) }
            var showAppearanceSheet by remember { mutableStateOf(false) }
            var appearanceUserEditToken by remember { mutableIntStateOf(0) }

            val applyThemeLocalOnly: (BackgroundThemeConfig) -> Unit = { updated ->
                backgroundTheme = updated
                BackgroundThemePrefs.save(context, updated)
            }
            val applyLanguageLocalOnly: (AppLanguage) -> Unit = { lang ->
                appLanguage = lang
                LanguagePrefs.save(context, lang)
            }
            val updateTheme: (BackgroundThemeConfig) -> Unit = { updated ->
                applyThemeLocalOnly(updated)
                appearanceUserEditToken++
            }
            val updateLanguage: (AppLanguage) -> Unit = { lang ->
                applyLanguageLocalOnly(lang)
                appearanceUserEditToken++
            }
            val toggleLanguage: () -> Unit = {
                val next = if (appLanguage == AppLanguage.ENGLISH) AppLanguage.VIETNAMESE else AppLanguage.ENGLISH
                updateLanguage(next)
            }

            SnapRollTheme(
                backgroundTheme = backgroundTheme,
                language = appLanguage
            ) {
                SnapRollRoot(
                    backgroundTheme = backgroundTheme,
                    appLanguage = appLanguage,
                    appearanceUserEditToken = appearanceUserEditToken,
                    onApplyCloudTheme = applyThemeLocalOnly,
                    onApplyCloudLanguage = applyLanguageLocalOnly,
                    onToggleLanguage = toggleLanguage,
                    onOpenAppearance = { showAppearanceSheet = true }
                )

                if (showAppearanceSheet) {
                    ThemeAndLanguageSheet(
                        themeConfig = backgroundTheme,
                        language = appLanguage,
                        onUpdateTheme = updateTheme,
                        onSelectLanguage = updateLanguage,
                        onDismiss = { showAppearanceSheet = false }
                    )
                }
            }
        }
    }
}

@Composable
fun SnapRollRoot(
    backgroundTheme: BackgroundThemeConfig,
    appLanguage: AppLanguage,
    appearanceUserEditToken: Int,
    onApplyCloudTheme: (BackgroundThemeConfig) -> Unit,
    onApplyCloudLanguage: (AppLanguage) -> Unit,
    onToggleLanguage: () -> Unit,
    onOpenAppearance: () -> Unit
) {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = auth.currentUser },
            onToggleLanguage = onToggleLanguage,
            onOpenAppearance = onOpenAppearance
        )
    } else {
        key(user.uid) {
            SnapRollAuthenticatedApp(
                currentUserId = user.uid,
                currentUserDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Guest",
                backgroundTheme = backgroundTheme,
                appLanguage = appLanguage,
                appearanceUserEditToken = appearanceUserEditToken,
                onApplyCloudTheme = onApplyCloudTheme,
                onApplyCloudLanguage = onApplyCloudLanguage,
                onToggleLanguage = onToggleLanguage,
                onOpenAppearance = onOpenAppearance
            )
        }
    }
}

@Composable
private fun SnapRollAuthenticatedApp(
    currentUserId: String,
    currentUserDisplayName: String,
    backgroundTheme: BackgroundThemeConfig,
    appLanguage: AppLanguage,
    appearanceUserEditToken: Int,
    onApplyCloudTheme: (BackgroundThemeConfig) -> Unit,
    onApplyCloudLanguage: (AppLanguage) -> Unit,
    onToggleLanguage: () -> Unit,
    onOpenAppearance: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(activity, context) { CredentialManager.create(activity ?: context) }

    val viewModel: SnapRollViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = SnapRollRepository(db)
                val localDb = SnapRollLocalDatabase.getInstance(app)
                SnapRollViewModel(
                    appContext = app.applicationContext,
                    repository = repository,
                    pendingShotDao = localDb.pendingShotDao(),
                    currentUserId = currentUserId,
                    currentUserDisplayName = currentUserDisplayName
                )
            }
        }
    )

    val geminiViewModel: GeminiDarkroomViewModel = viewModel(
        key = "gemini_$currentUserId",
        factory = viewModelFactory {
            initializer { GeminiDarkroomViewModel() }
        }
    )
    val currentLanguage = LocalAppStrings.current.language

    // Keep Guest Web App accent synchronized with the host's editable background theme
    LaunchedEffect(backgroundTheme) {
        val accentHex = String.format("#%06X", 0xFFFFFF and backgroundTheme.resolvedAccent().toArgb())
        viewModel.updateThemeAccentHex(accentHex)
    }

    // Push user-initiated theme/language edits to Firestore preferences
    LaunchedEffect(appearanceUserEditToken) {
        if (appearanceUserEditToken > 0) {
            viewModel.syncAppearancePreferences(backgroundTheme, appLanguage)
        }
    }

    val cloudPreferences by viewModel.cloudPreferences.collectAsStateWithLifecycle()
    val savedNickname by viewModel.savedNickname.collectAsStateWithLifecycle()
    var lastAppliedRemotePrefTs by remember(currentUserId) { mutableStateOf(0L) }

    // Apply incoming cloud theme & language preferences synced from other devices or Web
    LaunchedEffect(cloudPreferences) {
        val remote = cloudPreferences ?: return@LaunchedEffect
        val ts = remote.updatedAt?.toDate()?.time ?: 1L
        if (ts <= lastAppliedRemotePrefTs) return@LaunchedEffect
        lastAppliedRemotePrefTs = ts

        val remoteLang = AppLanguage.fromCode(remote.language)
        if (remoteLang != appLanguage) {
            onApplyCloudLanguage(remoteLang)
        }
        val bgPath = if (remote.customBgBase64.isNotBlank()) {
            BackgroundThemePrefs.saveCustomBackgroundFromBase64(context, remote.customBgBase64)
        } else {
            null
        }
        val mergedTheme = BackgroundThemeConfig(
            preset = BackgroundThemePreset.fromName(remote.themePreset),
            customHue = remote.customHue.toFloat().coerceIn(0f, 360f),
            useCustomHue = remote.useCustomHue,
            glowIntensity = remote.glowIntensity.toFloat().coerceIn(0.05f, 0.85f),
            customImagePath = bgPath,
            imageVeilAlpha = remote.imageVeilAlpha.toFloat().coerceIn(0.25f, 0.92f)
        )
        onApplyCloudTheme(mergedTheme)
    }

    val joinedEventsState by viewModel.joinedEventsState.collectAsStateWithLifecycle()
    val activeEventCode by viewModel.activeEventCode.collectAsStateWithLifecycle()
    val activeEvent by viewModel.activeEvent.collectAsStateWithLifecycle()
    val guestRoll by viewModel.guestRoll.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val cameraControls by viewModel.cameraControls.collectAsStateWithLifecycle()
    val galleryState by viewModel.galleryState.collectAsStateWithLifecycle()
    val displayGalleryItems by viewModel.displayGalleryItems.collectAsStateWithLifecycle()
    val effectiveLikedIds by viewModel.effectiveLikedIds.collectAsStateWithLifecycle()
    val effectiveShotsTaken by viewModel.effectiveShotsTaken.collectAsStateWithLifecycle()
    val unsyncedShots by viewModel.unsyncedShots.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSyncingQueue by viewModel.isSyncingQueue.collectAsStateWithLifecycle()
    val lightboxState by viewModel.lightboxState.collectAsStateWithLifecycle()
    val hostConsoleState by viewModel.hostConsoleState.collectAsStateWithLifecycle()
    val hubBusy by viewModel.hubBusy.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val webServerUrl by viewModel.webServerUrl.collectAsStateWithLifecycle()
    val publicWebBaseUrl by viewModel.publicWebBaseUrl.collectAsStateWithLifecycle()
    val showEventCoverIntro by viewModel.showEventCoverIntro.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedPhotoIds by viewModel.selectedPhotoIds.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val driveCloudState by viewModel.driveCloudState.collectAsStateWithLifecycle()

    val photoAiState by geminiViewModel.photoAiState.collectAsStateWithLifecycle()
    val eventStoryState by geminiViewModel.eventStoryState.collectAsStateWithLifecycle()
    val coachMessages by geminiViewModel.coachMessages.collectAsStateWithLifecycle()
    val coachUiState by geminiViewModel.coachUiState.collectAsStateWithLifecycle()

    var showQrPassDialog by remember { mutableStateOf(false) }
    var showGeminiStudio by remember { mutableStateOf(false) }
    var showDriveCloudSheet by remember { mutableStateOf(false) }
    var geminiInitialTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = activity ?: return@rememberLauncherForActivityResult
        try {
            val authResult = Identity.getAuthorizationClient(act).getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                viewModel.setDriveAccessToken(token)
            } else {
                viewModel.showMessage("Google Drive access was not granted")
            }
        } catch (e: Exception) {
            viewModel.showMessage(e.localizedMessage ?: "Google Drive authorization cancelled")
        }
    }

    val requestDriveAuthorization: () -> Unit = {
        val act = activity
        if (act == null) {
            viewModel.showMessage("Unable to start Google Drive authorization")
        } else {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(GoogleDriveService.SCOPE_DRIVE_FILE)))
                .build()
            Identity.getAuthorizationClient(act)
                .authorize(request)
                .addOnSuccessListener { authResult ->
                    if (authResult.hasResolution()) {
                        val pendingIntent = authResult.pendingIntent
                        if (pendingIntent != null) {
                            driveAuthLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        }
                    } else {
                        val token = authResult.accessToken
                        if (!token.isNullOrBlank()) {
                            viewModel.setDriveAccessToken(token)
                        } else {
                            viewModel.showMessage("Could not retrieve Google Drive token")
                        }
                    }
                }
                .addOnFailureListener { err ->
                    viewModel.showMessage(err.localizedMessage ?: "Google Drive authorization failed")
                }
        }
    }

    LaunchedEffect(lightboxState.item?.photoId) {
        geminiViewModel.resetPhotoInsightFor(lightboxState.item?.photoId)
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    // BackHandler for sub-screens when inside an Event
    BackHandler(enabled = activeEventCode != null) {
        when {
            showEventCoverIntro -> viewModel.dismissEventCoverIntro()
            showDriveCloudSheet -> showDriveCloudSheet = false
            showGeminiStudio -> showGeminiStudio = false
            lightboxState.item != null -> viewModel.closeLightbox()
            hostConsoleState.isOpen -> viewModel.closeHostConsole()
            showQrPassDialog -> showQrPassDialog = false
            isSelectionMode -> viewModel.toggleSelectionMode(false)
            activeTab == ActiveTab.GALLERY -> viewModel.selectTab(ActiveTab.CAMERA)
            else -> viewModel.exitEvent()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (activeEventCode == null) {
            EventHubScreen(
                userDisplayName = savedNickname.ifBlank { currentUserDisplayName },
                joinedEventsState = joinedEventsState,
                unsyncedCount = unsyncedShots.size,
                isOnline = isOnline,
                isBusy = hubBusy,
                onJoinEvent = { code, nick -> viewModel.joinEvent(code, nick) },
                onCreateEvent = { title, nick, maxShots, revealMode, delayHours, pin, coverUri, onDone ->
                    viewModel.createEvent(title, nick, maxShots, revealMode, delayHours, pin, coverUri, onDone)
                },
                onOpenJoinedEvent = { code -> viewModel.enterEvent(code) },
                onDeleteEventRoll = { code, isHost -> viewModel.deleteEventRoll(code, isHost) },
                onOpenAppearance = onOpenAppearance,
                onToggleLanguage = onToggleLanguage,
                onSignOut = {
                    viewModel.exitEvent()
                    signOutUser(credentialManager, scope)
                }
            )
        } else {
            val maxShots = (guestRoll?.maxShots ?: activeEvent?.maxShotsPerGuest ?: 27L).toInt()
            val isHost = activeEvent?.hostUid == currentUserId

            when (activeTab) {
                ActiveTab.CAMERA -> {
                    CameraViewfinderScreen(
                        event = activeEvent,
                        controls = cameraControls,
                        shotsTaken = effectiveShotsTaken,
                        maxShots = maxShots,
                        unsyncedShots = unsyncedShots,
                        isOnline = isOnline,
                        isSyncingQueue = isSyncingQueue,
                        showCoverIntro = showEventCoverIntro,
                        onDismissCoverIntro = viewModel::dismissEventCoverIntro,
                        onReopenCoverIntro = viewModel::reopenEventCoverIntro,
                        onSelectPreset = viewModel::selectPreset,
                        onCycleFlash = viewModel::cycleFlashMode,
                        onToggleDateStamp = viewModel::toggleDateStamp,
                        onToggleSound = viewModel::toggleShutterSound,
                        onFlipCamera = viewModel::flipCamera,
                        onCaptureStarted = { viewModel.setCapturing(true) },
                        onRawFileCaptured = { rawFile -> viewModel.processAndQueueShot(rawFile) },
                        onCaptureFailed = { msg ->
                            viewModel.setCapturing(false)
                            viewModel.showMessage(msg)
                        },
                        onRetryQueue = viewModel::retryOfflineUploadsNow,
                        onDiscardQueuedShot = viewModel::discardFailedShot,
                        onOpenDriveCloud = { showDriveCloudSheet = true },
                        onOpenQrPass = {
                            viewModel.ensureWebServerStarted()
                            showQrPassDialog = true
                        },
                        onOpenAppearance = onOpenAppearance,
                        onOpenGeminiStudio = {
                            geminiInitialTab = 1
                            showGeminiStudio = true
                        },
                        onSelectTab = viewModel::selectTab,
                        onExitEvent = viewModel::exitEvent
                    )
                }
                ActiveTab.GALLERY -> {
                    SharedGalleryScreen(
                        event = activeEvent,
                        isHost = isHost,
                        galleryState = galleryState,
                        items = displayGalleryItems,
                        likedPhotoIds = effectiveLikedIds,
                        shotsTaken = effectiveShotsTaken,
                        maxShots = maxShots,
                        isSelectionMode = isSelectionMode,
                        selectedPhotoIds = selectedPhotoIds,
                        downloadProgress = downloadProgress,
                        showCoverIntro = showEventCoverIntro,
                        onDismissCoverIntro = viewModel::dismissEventCoverIntro,
                        onReopenCoverIntro = viewModel::reopenEventCoverIntro,
                        onSelectFilter = viewModel::setGalleryFilter,
                        onSelectSort = viewModel::setGallerySort,
                        onRefresh = viewModel::refreshGallery,
                        onLoadMore = viewModel::loadMoreGallery,
                        onPhotoClick = viewModel::openLightbox,
                        onLikePhoto = viewModel::toggleLikePhoto,
                        onToggleSelectionMode = viewModel::toggleSelectionMode,
                        onTogglePhotoSelected = viewModel::togglePhotoSelected,
                        onSelectAllPhotos = viewModel::selectAllVisiblePhotos,
                        onDownloadSelectedToGallery = viewModel::downloadSelectedPhotosToGallery,
                        onExportSelectedToZip = viewModel::exportSelectedPhotosToZip,
                        onOpenQrPass = {
                            viewModel.ensureWebServerStarted()
                            showQrPassDialog = true
                        },
                        onOpenDriveCloud = { showDriveCloudSheet = true },
                        onOpenHostConsole = viewModel::openHostConsole,
                        onOpenAppearance = onOpenAppearance,
                        onOpenGeminiStudio = {
                            geminiInitialTab = 0
                            showGeminiStudio = true
                        },
                        onSelectTab = viewModel::selectTab,
                        onExitEvent = viewModel::exitEvent
                    )
                }
            }

            if (lightboxState.item != null) {
                val activeItem = lightboxState.item!!
                FullscreenLightboxOverlay(
                    state = lightboxState,
                    isLiked = effectiveLikedIds.contains(activeItem.photoId),
                    photoAiState = photoAiState,
                    onAnalyzePhoto = { bitmap ->
                        geminiViewModel.analyzePhoto(
                            photoId = activeItem.photoId,
                            bitmap = bitmap,
                            eventTitle = activeEvent?.title ?: "SnapRoll Event",
                            guestName = activeItem.guestName,
                            presetName = activeItem.preset.displayName,
                            language = currentLanguage
                        )
                    },
                    onDismissAiInsight = { geminiViewModel.resetPhotoInsightFor(null) },
                    onCopiedAiCaption = { msg -> viewModel.showMessage(msg) },
                    onDismiss = viewModel::closeLightbox,
                    onToggleLike = viewModel::toggleLikePhoto,
                    onSaveToGallery = viewModel::saveCurrentLightboxPhotoToGallery
                )
            }

            if (showGeminiStudio && activeEvent != null) {
                val currentEvent = activeEvent!!
                GeminiStudioBottomSheet(
                    eventTitle = currentEvent.title,
                    photoCount = displayGalleryItems.size,
                    storyState = eventStoryState,
                    coachMessages = coachMessages,
                    coachUiState = coachUiState,
                    initialTab = geminiInitialTab,
                    onGenerateRecap = {
                        val samples = displayGalleryItems.take(4).mapNotNull { photo ->
                            try {
                                when {
                                    !photo.localThumbPath.isNullOrBlank() -> BitmapFactory.decodeFile(photo.localThumbPath)
                                    photo.thumbBase64.isNotBlank() -> {
                                        val bytes = Base64.decode(photo.thumbBase64, Base64.DEFAULT)
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    }
                                    else -> null
                                }
                            } catch (_: Exception) {
                                null
                            }
                        }
                        val presetsSummary = displayGalleryItems
                            .groupingBy { it.preset.displayName }
                            .eachCount()
                            .entries
                            .joinToString(", ") { "${it.key} (${it.value})" }
                            .ifBlank { cameraControls.preset.displayName }

                        geminiViewModel.generateEventRecap(
                            eventTitle = currentEvent.title,
                            eventCode = currentEvent.eventCode,
                            totalPhotos = displayGalleryItems.size,
                            guestNames = displayGalleryItems.map { it.guestName },
                            presetsSummary = presetsSummary,
                            sampleBitmaps = samples,
                            language = currentLanguage
                        )
                    },
                    onSendCoachPrompt = { prompt ->
                        geminiViewModel.sendShotCoachMessage(
                            userPrompt = prompt,
                            eventTitle = currentEvent.title,
                            currentPresetName = cameraControls.preset.displayName,
                            shotsRemaining = (maxShots - effectiveShotsTaken).coerceAtLeast(0),
                            language = currentLanguage
                        )
                    },
                    onClearCoachChat = geminiViewModel::clearCoachChat,
                    onCopiedMessage = { msg -> viewModel.showMessage(msg) },
                    onDismiss = { showGeminiStudio = false }
                )
            }

            if (showQrPassDialog && activeEvent != null) {
                EventPassQrDialog(
                    event = activeEvent!!,
                    localWebServerUrl = webServerUrl,
                    publicWebBaseUrl = publicWebBaseUrl,
                    onUpdatePublicWebBaseUrl = viewModel::setPublicWebBaseUrl,
                    onDismiss = { showQrPassDialog = false },
                    onCopied = { msg -> viewModel.showMessage(msg) }
                )
            }

            if (showDriveCloudSheet && activeEvent != null) {
                val currentEvent = activeEvent!!
                GoogleDriveCloudSheet(
                    eventTitle = currentEvent.title,
                    eventCode = currentEvent.eventCode,
                    driveState = driveCloudState,
                    onConnectDrive = requestDriveAuthorization,
                    onToggleAutoBackup = viewModel::setDriveAutoBackup,
                    onBackupRollToDrive = viewModel::backupEventRollToDrive,
                    onRefreshDrivePhotos = viewModel::loadDriveImages,
                    onImportDrivePhotoToWeb = viewModel::importDrivePhotoToEvent,
                    onDismiss = { showDriveCloudSheet = false }
                )
            }

            if (hostConsoleState.isOpen && activeEvent != null) {
                val currentEvent = activeEvent!!
                HostConsoleBottomSheet(
                    event = currentEvent,
                    state = hostConsoleState,
                    onDismiss = viewModel::closeHostConsole,
                    onVerifyPin = viewModel::verifyHostPin,
                    onSetRevealMode = viewModel::updateEventRevealMode,
                    onUpdateEventCover = viewModel::updateActiveEventCover,
                    onToggleHidePhoto = viewModel::togglePhotoHiddenByHost,
                    onExportZipUri = viewModel::exportAllPhotosToZip,
                    onSaveAllToGallery = viewModel::saveAllEventPhotosToGallery,
                    onDeleteEvent = {
                        viewModel.closeHostConsole()
                        viewModel.deleteEventRoll(currentEvent.eventCode, isHost = true)
                    }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .navigationBarsPadding()
                .padding(top = 64.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(16.dp),
                containerColor = GraphiteElevated,
                contentColor = PureFrost,
                actionColor = backgroundTheme.resolvedAccentGlow()
            )
        }
    }
}
