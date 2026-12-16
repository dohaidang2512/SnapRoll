package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.EventDoc
import com.example.data.model.EventPhotoDoc
import com.example.data.model.GalleryPhotoItem
import com.example.data.model.RevealMode
import com.example.media.PhotoBitmapCache
import com.example.ui.components.DecodedPhotoImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.QrCodeMatrix
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SmokedCarbon
import com.example.ai.PhotoAiUiState
import com.example.viewmodel.HostConsoleState
import com.example.viewmodel.LightboxState

@Composable
fun FullscreenLightboxOverlay(
    state: LightboxState,
    isLiked: Boolean,
    photoAiState: PhotoAiUiState,
    onAnalyzePhoto: (Bitmap) -> Unit,
    onDismissAiInsight: () -> Unit,
    onCopiedAiCaption: (String) -> Unit,
    onDismiss: () -> Unit,
    onToggleLike: (GalleryPhotoItem) -> Unit,
    onSaveToGallery: () -> Unit,
    onRetryLoadFullRes: () -> Unit = {}
) {
    val item = state.item ?: return
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val accentGlow = LocalBackgroundTheme.current.resolvedAccentGlow()
    var zoomScale by remember(item.photoId) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.photoId) { mutableStateOf(Offset.Zero) }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onSaveToGallery()
    }

    val coroutineScope = rememberCoroutineScope()
    val fullCacheKey = remember(item.photoId, state.fullImageBytes?.size) {
        state.fullImageBytes?.let { PhotoBitmapCache.fullKey(item.photoId, it.size) }
    }
    val initialFullImage = remember(fullCacheKey) {
        fullCacheKey?.let { PhotoBitmapCache.get(it) }
    }
    val fullImageBitmap by produceState<ImageBitmap?>(
        initialValue = initialFullImage,
        key1 = fullCacheKey,
        key2 = state.fullImageBytes
    ) {
        val bytes = state.fullImageBytes
        val key = fullCacheKey
        if (bytes != null && key != null && value == null) {
            value = PhotoBitmapCache.decodeFullImage(key, bytes)
        } else if (bytes == null) {
            value = null
        }
    }

    val launchPhotoAnalysis: () -> Unit = {
        coroutineScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                try {
                    val fullBytes = state.fullImageBytes
                    when {
                        fullBytes != null -> BitmapFactory.decodeByteArray(fullBytes, 0, fullBytes.size)
                        !item.localThumbPath.isNullOrBlank() -> BitmapFactory.decodeFile(item.localThumbPath)
                        item.thumbBase64.isNotBlank() -> {
                            val bytes = Base64.decode(item.thumbBase64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                        else -> null
                    }
                } catch (_: Exception) {
                    null
                }
            }
            if (bmp != null) onAnalyzePhoto(bmp)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5050508))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                        zoomScale = newScale
                        panOffset = if (newScale > 1f) {
                            Offset(
                                x = (panOffset.x + pan.x).coerceIn(-400f, 400f),
                                y = (panOffset.y + pan.y).coerceIn(-600f, 600f)
                            )
                        } else Offset.Zero
                    }
                }
        ) {
            // High-Res Print Image (keeps cached thumbnail underneath until full-res finishes decoding)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    },
                contentAlignment = Alignment.Center
            ) {
                if (fullImageBitmap != null) {
                    Image(
                        bitmap = fullImageBitmap!!,
                        contentDescription = "Full resolution photo by ${item.guestName}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    DecodedPhotoImage(
                        photoId = item.photoId,
                        thumbBase64 = item.thumbBase64,
                        localFilePath = item.localThumbPath,
                        contentDescription = "Preview photo by ${item.guestName}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        imageUrl = item.thumbUrl
                    )
                }
            }

            if (state.isLoadingFullRes) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    deepTint = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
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
                            text = strings.loadingHighRes,
                            style = MaterialTheme.typography.labelSmall,
                            color = PureFrost
                        )
                    }
                }
            } else if (fullImageBitmap == null && !state.errorMessage.isNullOrBlank()) {
                LiquidGlassPill(
                    onClick = onRetryLoadFullRes,
                    deepTint = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag("lightbox_retry_button")
                ) {
                    Text(
                        text = "${state.errorMessage} · Tap to Retry",
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonError
                    )
                }
            }

            // Top Close & Stock Info HUD
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    deepTint = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${item.preset.stockCode} · FRAME #${item.shotNumber.toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PureFrost
                    )
                }

                LiquidGlassPill(
                    onClick = onDismiss,
                    deepTint = true,
                    modifier = Modifier.testTag("lightbox_close_button"),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = PureFrost,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Bottom Gemini AI Insight Card + Liquid Glass Metadata & Actions Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PhotoAiInsightCard(
                    state = photoAiState,
                    onRetry = launchPhotoAnalysis,
                    onDismiss = onDismissAiInsight,
                    onCopied = onCopiedAiCaption
                )

                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    deepTint = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.guestName,
                                style = MaterialTheme.typography.titleMedium,
                                color = PureFrost,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(item.preset.displayName)
                                    if (item.dateStampText.isNotBlank()) {
                                        append(" · ")
                                        append(item.dateStampText)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidGlassPill(
                                onClick = launchPhotoAnalysis,
                                enabled = photoAiState !is PhotoAiUiState.Loading,
                                selected = photoAiState is PhotoAiUiState.Success,
                                modifier = Modifier.testTag("lightbox_ai_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (photoAiState is PhotoAiUiState.Loading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = accentGlow, strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = strings.geminiCaptionButton,
                                            tint = accentGlow,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "AI",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PureFrost,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            LiquidGlassPill(
                                onClick = { onToggleLike(item) },
                                selected = isLiked,
                                modifier = Modifier.testTag("lightbox_like_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = stringResource(R.string.cd_like_photo),
                                        tint = if (isLiked) accentGlow else PureFrost,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = item.likeCount.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PureFrost
                                    )
                                }
                            }

                            LiquidGlassPill(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onSaveToGallery()
                                    }
                                },
                                enabled = state.fullImageBytes != null && !state.isSavingToGallery,
                                modifier = Modifier.testTag("lightbox_save_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (state.isSavingToGallery) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = PureFrost, strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = stringResource(R.string.save_to_gallery),
                                            tint = PureFrost,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = strings.saveButton,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PureFrost
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EventPassQrDialog(
    event: EventDoc,
    localWebServerUrl: String?,
    publicWebBaseUrl: String,
    onUpdatePublicWebBaseUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    var usePublicUrl by remember { mutableStateOf(localWebServerUrl.isNullOrBlank()) }
    var editablePublicUrl by remember(publicWebBaseUrl) { mutableStateOf(publicWebBaseUrl) }

    val accentHex = remember(accent) {
        String.format("#%06X", 0xFFFFFF and accent.toArgb())
    }
    val encodedAccent = Uri.encode(accentHex)
    val querySuffix = "/?code=${event.eventCode}&lang=${strings.language.code}&accent=$encodedAccent"

    val safePublicBase = editablePublicUrl.trim().trimEnd('/').let { candidate ->
        if (candidate.startsWith("https://", ignoreCase = true) || candidate.startsWith("http://", ignoreCase = true)) {
            candidate
        } else {
            "https://snaproll-five.vercel.app"
        }
    }
    val activeWebUrl = if (!usePublicUrl && !localWebServerUrl.isNullOrBlank()) {
        "${localWebServerUrl.trimEnd('/')}$querySuffix"
    } else {
        "$safePublicBase$querySuffix"
    }

    val shareLinkText = "${event.title} — SnapRoll Web Camera (No App Download): $activeWebUrl (Code: ${event.eventCode})"

    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(30.dp),
            deepTint = true,
            rubyAccentBorder = true,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.eventPassTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = PureFrost,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassPill(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = PureFrost, modifier = Modifier.size(18.dp))
                    }
                }

                Text(
                    text = strings.scanNoAppSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )

                // Toggle between Instant Venue Wi-Fi Web vs Hosted Public Web URL
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassPill(
                        onClick = { usePublicUrl = false },
                        selected = !usePublicUrl,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_mode_wifi_pill"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.Wifi, contentDescription = null, tint = if (!usePublicUrl) EmeraldSync else SilverMist, modifier = Modifier.size(15.dp))
                            Text(
                                text = strings.webModeWifi,
                                style = MaterialTheme.typography.labelSmall,
                                color = PureFrost,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    LiquidGlassPill(
                        onClick = { usePublicUrl = true },
                        selected = usePublicUrl,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_mode_public_pill"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = if (usePublicUrl) accentGlow else SilverMist, modifier = Modifier.size(15.dp))
                            Text(
                                text = strings.webModePublic,
                                style = MaterialTheme.typography.labelSmall,
                                color = PureFrost,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!usePublicUrl) {
                    Text(
                        text = if (!localWebServerUrl.isNullOrBlank()) strings.wifiServerLive else strings.wifiServerStarting,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!localWebServerUrl.isNullOrBlank()) EmeraldSync else QuartzAmber,
                        textAlign = TextAlign.Center
                    )
                } else {
                    OutlinedTextField(
                        value = editablePublicUrl,
                        onValueChange = {
                            editablePublicUrl = it
                            onUpdatePublicWebBaseUrl(it)
                        },
                        label = { Text(strings.publicUrlLabel) },
                        placeholder = { Text(strings.publicUrlHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("public_web_url_input"),
                        colors = snapRollTextFieldColors(),
                        shape = RoundedCornerShape(14.dp)
                    )
                }

                QrCodeMatrix(content = activeWebUrl, sizeDp = 186.dp)

                LiquidGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = event.eventCode,
                            style = MaterialTheme.typography.headlineMedium,
                            color = accentGlow
                        )
                        Text(
                            text = activeWebUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMist,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Text(
                    text = strings.exposuresPerGuest(
                        event.maxShotsPerGuest,
                        event.resolvedRevealMode() == RevealMode.INSTANT
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )

                // Open Web Camera in Browser button
                OutlinedButton(
                    onClick = {
                        val parsed = Uri.parse(activeWebUrl)
                        val scheme = parsed.scheme?.lowercase()
                        if (scheme == "https" || scheme == "http") {
                            runCatching {
                                val browserIntent = Intent(Intent.ACTION_VIEW, parsed)
                                context.startActivity(browserIntent)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_web_camera_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, accentGlow)
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, tint = accentGlow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(strings.openWebPreview, color = PureFrost, fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("SnapRoll Web Link", activeWebUrl))
                            onCopied(activeWebUrl)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_event_code_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = PureFrost, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(strings.copyLink, color = PureFrost, maxLines = 1)
                    }

                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareLinkText)
                            }
                            context.startActivity(Intent.createChooser(intent, strings.eventPassTitle))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_event_code_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, tint = PureFrost, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(strings.shareButton, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostConsoleBottomSheet(
    event: EventDoc,
    state: HostConsoleState,
    isDeletingEvent: Boolean = false,
    onDismiss: () -> Unit,
    onVerifyPin: (String) -> Unit,
    onSetRevealMode: (RevealMode, Int) -> Unit,
    onUpdateEventCover: (Uri?) -> Unit,
    onToggleHidePhoto: (EventPhotoDoc) -> Unit,
    onExportZipUri: (android.net.Uri) -> Unit,
    onSaveAllToGallery: () -> Unit,
    onDeleteEvent: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteTriggeredInSheet by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(isDeletingEvent) {
        if (deleteTriggeredInSheet && !isDeletingEvent) {
            showDeleteConfirm = false
            deleteTriggeredInSheet = false
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val action = pendingExportAction
        pendingExportAction = null
        action?.invoke()
    }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateEventCover(uri)
        }
    }

    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            onExportZipUri(uri)
        }
    }

    fun runWithNotifPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingExportAction = action
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isDeletingEvent) onDismiss() },
        sheetState = sheetState,
        containerColor = SmokedCarbon,
        contentColor = PureFrost
    ) {
        if (!state.isPinUnlocked) {
            var pinInput by remember { mutableStateOf("") }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = strings.unlockHostConsole,
                    style = MaterialTheme.typography.headlineMedium,
                    color = PureFrost
                )
                Text(
                    text = strings.unlockHostPinBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter(Char::isDigit).take(6) },
                    label = { Text(strings.hostPinLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("host_pin_verify_input"),
                    colors = snapRollTextFieldColors(),
                    shape = RoundedCornerShape(14.dp)
                )
                if (!state.statusMessage.isNullOrBlank()) {
                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonError
                    )
                }
                Button(
                    onClick = { onVerifyPin(pinInput) },
                    enabled = pinInput.length >= 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("host_pin_unlock_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                ) {
                    Text(strings.unlockControls, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
            }
        } else {
            val isExporting = state.exportProgress != null
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.hostConsoleTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = PureFrost
                            )
                            val resolvedTotalFrames = maxOf(
                                event.totalPhotosCount,
                                state.totalPhotosCount,
                                state.moderationPhotos.size.toLong()
                            )
                            Text(
                                text = strings.hostMetrics(event.eventCode, state.guestCount, resolvedTotalFrames),
                                style = MaterialTheme.typography.labelSmall,
                                color = SilverMist
                            )
                        }
                        LiquidGlassPill(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = PureFrost, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (!state.statusMessage.isNullOrBlank()) {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldSync
                            )
                        }
                    }
                }

                // Controlled Reveal Toggle Card
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = strings.filmDevelopmentReveal,
                                style = MaterialTheme.typography.titleMedium,
                                color = PureFrost
                            )
                            Text(
                                text = if (event.isCurrentlyDeveloping()) {
                                    strings.revealStatusLocked
                                } else {
                                    strings.revealStatusLive
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onSetRevealMode(RevealMode.INSTANT, 0) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_develop_now_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (!event.isCurrentlyDeveloping()) GraphiteSurface else accent,
                                        contentColor = PureFrost
                                    )
                                ) {
                                    Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.developNow, style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    onClick = { onSetRevealMode(RevealMode.SCHEDULED, 4) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_schedule_reveal_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, QuartzAmber)
                                ) {
                                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = QuartzAmber, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.lockPlus4h, color = QuartzAmber, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                // Event Start Cover Picture Card
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = strings.eventStartCoverSection,
                                style = MaterialTheme.typography.titleMedium,
                                color = PureFrost
                            )
                            if (event.coverBase64.isNotBlank()) {
                                DecodedPhotoImage(
                                    photoId = "host_cover_${event.eventCode}_${event.coverBase64.length}",
                                    thumbBase64 = event.coverBase64,
                                    localFilePath = null,
                                    contentDescription = strings.eventStartCoverSection,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(126.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        coverPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_upload_cover_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                                ) {
                                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = accentGlow, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(
                                        text = if (event.coverBase64.isNotBlank()) strings.changeEventCover else strings.pickEventCover,
                                        color = PureFrost,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                                if (event.coverBase64.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { onUpdateEventCover(null) },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("host_remove_cover_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, CrimsonError.copy(alpha = 0.6f))
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = strings.removeEventCover, tint = CrimsonError, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Bulk Export Actions Card (SAF ZIP + MediaStore Gallery)
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        rubyAccentBorder = true,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Archive, contentDescription = null, tint = accentGlow, modifier = Modifier.size(20.dp))
                                Text(
                                    text = strings.bulkEventExport,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PureFrost
                                )
                            }

                            if (state.exportProgress != null) {
                                val pct = if (state.exportProgress.total > 0) {
                                    state.exportProgress.completed.toFloat() / state.exportProgress.total.toFloat()
                                } else 0f
                                Text(
                                    text = state.exportProgress.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = QuartzAmber
                                )
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = accent,
                                    trackColor = GraphiteSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        runWithNotifPermission {
                                            createZipLauncher.launch("SnapRoll_${event.eventCode}.zip")
                                        }
                                    },
                                    enabled = !isExporting,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_export_zip_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                                ) {
                                    Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.exportZipBundle, style = MaterialTheme.typography.labelLarge)
                                }

                                OutlinedButton(
                                    onClick = {
                                        runWithNotifPermission {
                                            onSaveAllToGallery()
                                        }
                                    },
                                    enabled = !isExporting,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_save_all_gallery_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = PureFrost, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.saveAllGallery, color = PureFrost, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                // Moderation List Header
                item {
                    Text(
                        text = strings.frameModeration(state.moderationPhotos.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = PureFrost,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (state.isLoadingModeration) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent)
                        }
                    }
                } else if (state.moderationPhotos.isEmpty()) {
                    item {
                        Text(
                            text = strings.noGuestFramesYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(state.moderationPhotos, key = { it.id }) { photo ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(GraphiteSurface)
                                .border(
                                    1.dp,
                                    if (photo.hiddenByHost) CrimsonError.copy(alpha = 0.5f) else Color(0x22FFFFFF),
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DecodedPhotoImage(
                                photoId = photo.id,
                                thumbBase64 = photo.thumbBase64,
                                localFilePath = null,
                                contentDescription = "Frame by ${photo.guestName}",
                                modifier = Modifier
                                    .size(56.dp)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop,
                                imageUrl = photo.thumbUrl
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${photo.guestName} · #${photo.shotNumber}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PureFrost
                                )
                                Text(
                                    text = if (photo.hiddenByHost) strings.hiddenFromGuests else strings.visibleLikes(photo.likeCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (photo.hiddenByHost) CrimsonError else SilverMist
                                )
                            }
                            LiquidGlassPill(
                                onClick = { onToggleHidePhoto(photo) },
                                selected = photo.hiddenByHost,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("moderate_photo_${photo.id}"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (photo.hiddenByHost) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                        contentDescription = if (photo.hiddenByHost) strings.showAction else strings.hideAction,
                                        tint = if (photo.hiddenByHost) EmeraldSync else CrimsonError,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (photo.hiddenByHost) strings.showAction else strings.hideAction,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PureFrost
                                    )
                                }
                            }
                        }
                    }
                }

                // Danger Zone: Permanently Delete Event Roll
                item {
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = strings.deleteEventDangerSection,
                                style = MaterialTheme.typography.titleMedium,
                                color = CrimsonError
                            )
                            Text(
                                text = strings.deleteEventHostBody(event.title, event.eventCode),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                            OutlinedButton(
                                onClick = { showDeleteConfirm = true },
                                enabled = !isExporting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("host_delete_event_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, CrimsonError.copy(alpha = 0.7f))
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = CrimsonError,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = strings.deleteEventAction,
                                    color = CrimsonError,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingEvent) showDeleteConfirm = false },
            containerColor = SmokedCarbon,
            titleContentColor = PureFrost,
            textContentColor = SilverMist,
            title = {
                Text(
                    text = strings.deleteEventHostTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = PureFrost
                )
            },
            text = {
                Text(
                    text = strings.deleteEventHostBody(event.title, event.eventCode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    enabled = !isDeletingEvent,
                    modifier = Modifier.testTag("host_cancel_delete_event_button")
                ) {
                    Text(strings.cancelButton, color = SilverMist)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTriggeredInSheet = true
                        onDeleteEvent()
                    },
                    enabled = !isDeletingEvent,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = PureFrost
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("host_confirm_delete_event_button")
                ) {
                    if (isDeletingEvent) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = PureFrost,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(strings.deletingEventLabel, fontWeight = FontWeight.Bold)
                    } else {
                        Text(strings.deleteEventAction, fontWeight = FontWeight.Bold)
                    }
                }
            }
        )
    }
}
