package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.PendingShotEntity
import com.example.data.local.ShotUploadStatus
import com.example.data.model.EventDoc
import com.example.data.model.FilmPreset
import com.example.data.model.FlashMode
import com.example.media.FilmProcessor
import com.example.media.ShutterFeedback
import com.example.ui.components.EventStartCoverOverlay
import com.example.ui.components.FloatingModeToggle
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.RubyShutterButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SmokedCarbon
import com.example.viewmodel.ActiveTab
import com.example.viewmodel.CameraControlsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CameraViewfinderScreen(
    event: EventDoc?,
    controls: CameraControlsState,
    shotsTaken: Int,
    maxShots: Int,
    unsyncedShots: List<PendingShotEntity>,
    isOnline: Boolean,
    isSyncingQueue: Boolean,
    showCoverIntro: Boolean,
    onDismissCoverIntro: () -> Unit,
    onReopenCoverIntro: () -> Unit,
    onSelectPreset: (FilmPreset) -> Unit,
    onCycleFlash: () -> Unit,
    onToggleDateStamp: () -> Unit,
    onToggleSound: () -> Unit,
    onFlipCamera: () -> Unit,
    onCaptureStarted: () -> Unit,
    onRawFileCaptured: (File) -> Unit,
    onCaptureFailed: (String) -> Unit,
    onRetryQueue: () -> Unit,
    onDiscardQueuedShot: (String) -> Unit,
    onOpenDriveCloud: () -> Unit,
    onOpenQrPass: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenGeminiStudio: () -> Unit,
    onSelectTab: (ActiveTab) -> Unit,
    onExitEvent: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var boundCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var showScreenFlashOverlay by remember { mutableStateOf(false) }
    var showShutterBlink by remember { mutableStateOf(false) }
    var showFlipFeedback by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showCenterTools by remember { mutableStateOf(false) }
    var cameraBindError by remember { mutableStateOf<String?>(null) }

    val remainingShots = (maxShots - shotsTaken).coerceAtLeast(0)
    val rollFinished = remainingShots <= 0
    val pendingForEvent = remember(unsyncedShots, event?.eventCode) {
        unsyncedShots.filter { it.eventCode == event?.eventCode }
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Bind CameraX whenever permission or lensFacing changes
    LaunchedEffect(hasCameraPermission, controls.lensFacing) {
        if (!hasCameraPermission) return@LaunchedEffect
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                boundCameraProvider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                val selector = CameraSelector.Builder()
                    .requireLensFacing(controls.lensFacing)
                    .build()

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                imageCapture = capture
                cameraBindError = null
            } catch (e: Exception) {
                Log.w("CameraViewfinder", "Camera binding failed: ${e.message}")
                cameraBindError = "Camera unavailable on this device — check lens or permissions."
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Safe non-blocking unbind on dispose (fixes blocking .get() debug bug)
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                boundCameraProvider?.unbindAll()
            }
        }
    }

    fun triggerCapture() {
        val capture = imageCapture ?: run {
            onCaptureFailed("Camera viewfinder is still warming up")
            return
        }
        if (rollFinished || controls.isCapturing) return

        showCenterTools = false
        onCaptureStarted()
        ShutterFeedback.triggerHapticShutter(context)
        if (controls.shutterSoundEnabled) {
            scope.launch { ShutterFeedback.playMechanicalShutterSound() }
        }

        capture.flashMode = if (controls.flashMode == FlashMode.HARDWARE) {
            ImageCapture.FLASH_MODE_ON
        } else {
            ImageCapture.FLASH_MODE_OFF
        }

        scope.launch {
            if (controls.flashMode == FlashMode.SCREEN_FLASH) {
                showScreenFlashOverlay = true
                delay(180L)
            } else {
                showShutterBlink = true
            }

            val rawFile = File(context.cacheDir, "raw_${System.currentTimeMillis()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()
            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        scope.launch {
                            delay(90L)
                            showScreenFlashOverlay = false
                            showShutterBlink = false
                        }
                        onRawFileCaptured(rawFile)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        showScreenFlashOverlay = false
                        showShutterBlink = false
                        rawFile.delete()
                        onCaptureFailed(exception.localizedMessage ?: "Shutter capture failed")
                    }
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        if (hasCameraPermission) {
            // Live CameraX Full-Bleed Viewfinder
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            // Live Film Preset Atmosphere Tint Overlay (Transparent for NO_FILTER)
            val presetAtmosphereColor = when (controls.preset) {
                FilmPreset.NO_FILTER -> Color.Transparent
                FilmPreset.WARM_GOLD -> Color(0x1FFFB347)
                FilmPreset.CRISP_FUJI -> Color(0x1C2DD4BF)
                FilmPreset.BW_RETRO -> Color(0x2E18181B)
                FilmPreset.RUBY_NOIR -> Color(0x24E11D48)
            }
            if (presetAtmosphereColor != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(presetAtmosphereColor)
                )
            }

            // Subtle Rangefinder Corner Gradient + Double-Tap to Flip Camera Gesture
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xA6070709),
                                Color.Transparent,
                                Color.Transparent,
                                Color(0xCC070709)
                            )
                        )
                    )
                    .pointerInput(hasCameraPermission) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (!controls.isCapturing) {
                                    ShutterFeedback.triggerHapticShutter(context)
                                    onFlipCamera()
                                    scope.launch {
                                        showFlipFeedback = true
                                        delay(550L)
                                        showFlipFeedback = false
                                    }
                                }
                            }
                        )
                    }
                    .testTag("camera_viewfinder_gesture_layer")
            )

            // Brief centered glass flip indicator on double-tap
            AnimatedVisibility(
                visible = showFlipFeedback,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(240)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    deepTint = true,
                    rubyAccentBorder = true,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cameraswitch,
                        contentDescription = strings.flipLensAction,
                        tint = PureFrost,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            if (controls.dateStampEnabled) {
                Text(
                    text = FilmProcessor.currentDateStamp(),
                    style = MaterialTheme.typography.labelLarge,
                    color = QuartzAmber.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 24.dp, bottom = 228.dp)
                )
            }

            if (cameraBindError != null) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    shape = RoundedCornerShape(22.dp),
                    deepTint = true,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Text(
                        text = cameraBindError!!,
                        style = MaterialTheme.typography.bodyLarge,
                        color = PureFrost
                    )
                }
            }
        } else {
            // Permission Request Liquid Glass Card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                    shape = RoundedCornerShape(28.dp),
                    deepTint = true,
                    rubyAccentBorder = true,
                    contentPadding = PaddingValues(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = accentGlow,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = strings.cameraPermissionTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = PureFrost
                        )
                        Text(
                            text = strings.cameraPermissionBody,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("grant_camera_permission_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = PureFrost
                            )
                        ) {
                            Text(
                                text = strings.enableViewfinder,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Clean Minimal Top HUD: Back button + Shot Counter (all other button tags live inside the Center Button!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassPill(
                onClick = onExitEvent,
                deepTint = true,
                modifier = Modifier.testTag("camera_back_button"),
                contentPadding = PaddingValues(12.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = PureFrost,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Remaining Shots Counter Badge
            LiquidGlassSurface(
                shape = CircleShape,
                deepTint = true,
                rubyAccentBorder = remainingShots <= 5,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("remaining_shots_badge")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (remainingShots > 0) accentGlow else SilverMist)
                    )
                    Text(
                        text = "${remainingShots.toString().padStart(2, '0')} / $maxShots",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureFrost,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Roll Complete Overlay Card (when remainingShots == 0)
        AnimatedVisibility(
            visible = rollFinished && hasCameraPermission && !showCenterTools,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
        ) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(26.dp),
                deepTint = true,
                rubyAccentBorder = true,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.rollCompleteTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PureFrost
                    )
                    Text(
                        text = strings.rollCompleteBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist
                    )
                    Button(
                        onClick = { onSelectTab(ActiveTab.GALLERY) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("roll_complete_view_gallery_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                    ) {
                        Text(
                            text = strings.openSharedGallery,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Bottom Liquid Glass Camera Control Deck + Expandable Center Hub Tools Tray
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Expandable Center Button Tag Hub (consolidates ALL camera action button tags in one centered glass tray)
            AnimatedVisibility(
                visible = showCenterTools,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(26.dp),
                    deepTint = true,
                    rubyAccentBorder = true,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Flash Mode Tag
                        LiquidGlassPill(
                            onClick = onCycleFlash,
                            selected = controls.flashMode != FlashMode.OFF,
                            modifier = Modifier.testTag("flash_mode_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val flashIcon = when (controls.flashMode) {
                                    FlashMode.OFF -> Icons.Filled.FlashOff
                                    FlashMode.HARDWARE -> Icons.Filled.FlashOn
                                    FlashMode.SCREEN_FLASH -> Icons.Filled.WbSunny
                                }
                                Icon(
                                    imageVector = flashIcon,
                                    contentDescription = stringResource(R.string.cd_flash_mode),
                                    tint = if (controls.flashMode != FlashMode.OFF) QuartzAmber else PureFrost,
                                    modifier = Modifier.size(16.dp)
                                )
                                val flashLabel = when (controls.flashMode) {
                                    FlashMode.OFF -> strings.flashOff
                                    FlashMode.HARDWARE -> strings.flashOn
                                    FlashMode.SCREEN_FLASH -> strings.flashScreen
                                }
                                Text(text = flashLabel, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        // Date Stamp Tag
                        LiquidGlassPill(
                            onClick = onToggleDateStamp,
                            selected = controls.dateStampEnabled,
                            modifier = Modifier.testTag("date_stamp_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarToday,
                                    contentDescription = stringResource(R.string.cd_date_stamp),
                                    tint = if (controls.dateStampEnabled) QuartzAmber else SilverMist,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (controls.dateStampEnabled) strings.dateOn else strings.dateOff,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PureFrost
                                )
                            }
                        }

                        // Shutter Sound Tag
                        LiquidGlassPill(
                            onClick = onToggleSound,
                            selected = controls.shutterSoundEnabled,
                            modifier = Modifier.testTag("shutter_sound_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (controls.shutterSoundEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                    contentDescription = stringResource(R.string.cd_shutter_sound),
                                    tint = if (controls.shutterSoundEnabled) PureFrost else SilverMist,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (controls.shutterSoundEnabled) strings.soundOnLabel else strings.soundOffLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PureFrost
                                )
                            }
                        }

                        // Flip Lens Tag
                        LiquidGlassPill(
                            onClick = onFlipCamera,
                            modifier = Modifier.testTag("camera_flip_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Cameraswitch,
                                    contentDescription = stringResource(R.string.cd_flip_camera),
                                    tint = PureFrost,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(text = strings.flipLensAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        // QR Web Pass Tag
                        LiquidGlassPill(
                            onClick = {
                                showCenterTools = false
                                onOpenQrPass()
                            },
                            modifier = Modifier.testTag("camera_event_pass_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCode2,
                                    contentDescription = stringResource(R.string.cd_event_qr),
                                    tint = accentGlow,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = event?.eventCode ?: "QR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PureFrost,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Upload Queue Tag
                        LiquidGlassPill(
                            onClick = {
                                showCenterTools = false
                                showQueueSheet = true
                            },
                            modifier = Modifier.testTag("upload_queue_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val (icon, tint, label) = when {
                                    !isOnline -> Triple(Icons.Filled.CloudOff, AmberPending, "${pendingForEvent.size}")
                                    pendingForEvent.isNotEmpty() || isSyncingQueue -> Triple(Icons.Filled.CloudUpload, QuartzAmber, "${pendingForEvent.size}")
                                    else -> Triple(Icons.Filled.CloudDone, EmeraldSync, strings.syncOk)
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = stringResource(R.string.cd_upload_queue),
                                    tint = tint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(text = label, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        // Google Drive Permanent Cloud Tag
                        LiquidGlassPill(
                            onClick = {
                                showCenterTools = false
                                onOpenDriveCloud()
                            },
                            modifier = Modifier.testTag("camera_drive_cloud_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddToDrive,
                                    contentDescription = strings.driveCloudTag,
                                    tint = EmeraldSync,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(text = strings.driveCloudTag, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        // Gemini AI Shot Coach Tag
                        LiquidGlassPill(
                            onClick = {
                                showCenterTools = false
                                onOpenGeminiStudio()
                            },
                            selected = true,
                            modifier = Modifier.testTag("camera_gemini_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = strings.geminiTagLabel,
                                    tint = accentGlow,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = strings.geminiTagLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PureFrost,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Theme & Language Tag
                        LiquidGlassPill(
                            onClick = {
                                showCenterTools = false
                                onOpenAppearance()
                            },
                            modifier = Modifier.testTag("camera_theme_pill"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Palette,
                                    contentDescription = strings.appearanceTitle,
                                    tint = accentGlow,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(text = strings.appearanceTitle, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        // View Event Start Cover Tag (if host uploaded a cover theme)
                        if (!event?.coverBase64.isNullOrBlank()) {
                            LiquidGlassPill(
                                onClick = {
                                    showCenterTools = false
                                    onReopenCoverIntro()
                                },
                                modifier = Modifier.testTag("camera_view_cover_pill"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Image,
                                        contentDescription = strings.viewCoverAction,
                                        tint = QuartzAmber,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(text = strings.viewCoverAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                }
                            }
                        }
                    }
                }
            }

            // Film Preset Floating Pills (including NO_FILTER Original mode)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(FilmPreset.entries) { preset ->
                    val isSelected = controls.preset == preset
                    val presetTitle = if (preset == FilmPreset.NO_FILTER) strings.noFilterLabel else preset.displayName
                    LiquidGlassPill(
                        onClick = { onSelectPreset(preset) },
                        selected = isSelected,
                        deepTint = isSelected,
                        modifier = Modifier.testTag("preset_pill_${preset.name.lowercase()}"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = presetTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) PureFrost else SilverMist
                            )
                            Text(
                                text = preset.stockCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) accentGlow else Color(0xFF71717A)
                            )
                        }
                    }
                }
            }

            // Centered Tactile Ruby Shutter Button
            RubyShutterButton(
                onClick = { triggerCapture() },
                enabled = hasCameraPermission && !rollFinished && cameraBindError == null,
                isCapturing = controls.isCapturing
            )

            // Center Floating Liquid Glass Dock: [Camera] (Center Tools Hub Button) [Gallery]
            FloatingModeToggle(
                activeTab = ActiveTab.CAMERA,
                onSelectTab = { tab ->
                    showCenterTools = false
                    onSelectTab(tab)
                },
                centerToolsExpanded = showCenterTools,
                centerBadgeCount = pendingForEvent.size,
                onToggleCenterTools = { showCenterTools = !showCenterTools }
            )
        }

        // Simulated Warm Screen-Flash Overlay (for front camera / low light)
        val flashAlpha by animateFloatAsState(
            targetValue = if (showScreenFlashOverlay) 0.96f else 0f,
            animationSpec = tween(durationMillis = 120),
            label = "screen_flash_alpha"
        )
        if (flashAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFFF4E0).copy(alpha = flashAlpha))
            )
        }

        // Crisp Mechanical Shutter Curtain Blink
        val blinkAlpha by animateFloatAsState(
            targetValue = if (showShutterBlink) 0.85f else 0f,
            animationSpec = tween(durationMillis = 70),
            label = "shutter_blink_alpha"
        )
        if (blinkAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBlack.copy(alpha = blinkAlpha))
            )
        }

        // Event Start Cover Picture Splash Overlay
        if (showCoverIntro && event != null && event.coverBase64.isNotBlank()) {
            EventStartCoverOverlay(
                eventTitle = event.title,
                eventCode = event.eventCode,
                hostName = event.hostName,
                maxShots = event.maxShotsPerGuest,
                coverBase64 = event.coverBase64,
                onDismiss = onDismissCoverIntro
            )
        }
    }

    // Offline Upload Queue Bottom Sheet
    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = SmokedCarbon,
            contentColor = PureFrost
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.offlineUploadQueue,
                            style = MaterialTheme.typography.titleLarge,
                            color = PureFrost
                        )
                        Text(
                            text = if (isOnline) strings.queueConnectedDesc else strings.queueOfflineDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isOnline) EmeraldSync else AmberPending
                        )
                    }
                    LiquidGlassPill(
                        onClick = onRetryQueue,
                        modifier = Modifier.testTag("queue_retry_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = strings.retryButton, tint = PureFrost, modifier = Modifier.size(16.dp))
                            Text(strings.retryButton, style = MaterialTheme.typography.labelMedium, color = PureFrost)
                        }
                    }
                }

                if (pendingForEvent.isEmpty()) {
                    Text(
                        text = strings.allFramesSynced,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    pendingForEvent.take(8).forEach { shot ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF1A1A22))
                                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                val shotPreset = FilmPreset.fromRaw(shot.preset)
                                val shotPresetName = if (shotPreset == FilmPreset.NO_FILTER) strings.noFilterLabel else shotPreset.displayName
                                Text(
                                    text = "#${shot.shotNumber} · $shotPresetName",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PureFrost
                                )
                                Text(
                                    text = shot.lastError ?: strings.waitingToUpload,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (shot.status == ShotUploadStatus.FAILED) CrimsonError else SilverMist
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = shot.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (shot.status == ShotUploadStatus.FAILED) CrimsonError else QuartzAmber
                                )
                                IconButton(
                                    onClick = { onDiscardQueuedShot(shot.photoId) },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("discard_queued_shot_${shot.photoId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove queued shot",
                                        tint = CrimsonError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
