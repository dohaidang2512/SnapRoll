package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.media.PhotoBitmapCache
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.GlassFillDark
import com.example.ui.theme.GlassFillDeep
import com.example.ui.theme.GlassHighlightBottom
import com.example.ui.theme.GlassHighlightTop
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PureFrost
import com.example.ui.theme.SilverMist
import com.example.viewmodel.ActiveTab
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Multi-layered iOS-inspired dark monochrome Liquid Glass surface with a 1dp top-specular
 * refraction border, smoked ambient depth, and optional ruby active highlight.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    deepTint: Boolean = false,
    rubyAccentBorder: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()
    val fillBrush = remember(deepTint) {
        if (deepTint) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xD91A1A22),
                    GlassFillDeep,
                    Color(0xE609090D)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xB3282833),
                    GlassFillDark,
                    Color(0xB3101016)
                )
            )
        }
    }
    val borderBrush = remember(rubyAccentBorder, accent, accentGlow) {
        if (rubyAccentBorder) {
            Brush.verticalGradient(
                colors = listOf(
                    accentGlow.copy(alpha = 0.85f),
                    accent.copy(alpha = 0.45f),
                    GlassHighlightBottom
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    GlassHighlightTop,
                    Color(0x24FFFFFF),
                    GlassHighlightBottom
                )
            )
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = if (rubyAccentBorder) accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.6f)
            )
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidGlassPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    deepTint: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "glass_pill_scale"
    )

    LiquidGlassSurface(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = PureFrost),
                role = Role.Button,
                onClick = onClick
            ),
        shape = CircleShape,
        deepTint = deepTint,
        rubyAccentBorder = selected,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun RubyShutterButton(
    onClick: () -> Unit,
    enabled: Boolean,
    isCapturing: Boolean,
    modifier: Modifier = Modifier
) {
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerScale by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.88f
            pressed || isCapturing -> 0.84f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutter_scale"
    )

    Box(
        modifier = modifier
            .size(82.dp)
            .testTag("camera_shutter_button")
            .drawBehind {
                if (enabled) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.42f),
                                Color.Transparent
                            )
                        ),
                        radius = size.minDimension * 0.72f
                    )
                }
            }
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xCC2C2C36), Color(0xE6111116))
                )
            )
            .border(
                width = 2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(GlassHighlightTop, Color(0x33FFFFFF))
                ),
                shape = CircleShape
            )
            .clickable(
                enabled = enabled && !isCapturing,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = PureFrost),
                role = Role.Button,
                onClickLabel = stringResource(R.string.cd_shutter_button),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .scale(innerScale)
                .clip(CircleShape)
                .background(
                    if (enabled) {
                        Brush.verticalGradient(
                            colors = listOf(accentGlow, accent, accent.copy(alpha = 0.8f))
                        )
                    } else {
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF3A3A44), Color(0xFF23232A))
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (enabled) Color(0x88FFFFFF) else Color(0x33FFFFFF),
                    shape = CircleShape
                )
        )
    }
}

@Composable
fun FloatingModeToggle(
    activeTab: ActiveTab,
    onSelectTab: (ActiveTab) -> Unit,
    modifier: Modifier = Modifier,
    centerToolsExpanded: Boolean = false,
    centerBadgeCount: Int = 0,
    onToggleCenterTools: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()
    val centerScale by animateFloatAsState(
        targetValue = if (centerToolsExpanded) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "center_hub_scale"
    )

    LiquidGlassSurface(
        modifier = modifier,
        shape = CircleShape,
        deepTint = true,
        rubyAccentBorder = centerToolsExpanded,
        contentPadding = PaddingValues(4.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeSegmentItem(
                label = strings.cameraTab,
                icon = Icons.Filled.CameraAlt,
                selected = activeTab == ActiveTab.CAMERA,
                testTag = "mode_toggle_camera",
                onClick = { onSelectTab(ActiveTab.CAMERA) }
            )

            if (onToggleCenterTools != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .scale(centerScale)
                        .testTag("center_hub_tools_button")
                        .clip(CircleShape)
                        .background(
                            if (centerToolsExpanded) {
                                Brush.verticalGradient(listOf(accentGlow, accent))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFF2B2B36), Color(0xFF17171F)))
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = if (centerToolsExpanded) PureFrost.copy(alpha = 0.7f) else GlassHighlightTop,
                            shape = CircleShape
                        )
                        .clickable(
                            role = Role.Button,
                            onClickLabel = strings.centerToolsButton,
                            onClick = onToggleCenterTools
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (centerToolsExpanded) Icons.Filled.Close else Icons.Filled.Tune,
                        contentDescription = strings.centerToolsButton,
                        tint = PureFrost,
                        modifier = Modifier.size(21.dp)
                    )
                    if (centerBadgeCount > 0 && !centerToolsExpanded) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accentGlow)
                        )
                    }
                }
            }

            ModeSegmentItem(
                label = strings.galleryTab,
                icon = Icons.Filled.PhotoLibrary,
                selected = activeTab == ActiveTab.GALLERY,
                testTag = "mode_toggle_gallery",
                onClick = { onSelectTab(ActiveTab.GALLERY) }
            )
        }
    }
}

@Composable
fun EventStartCoverOverlay(
    eventTitle: String,
    eventCode: String,
    hostName: String,
    maxShots: Long,
    coverBase64: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xEB050508))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clickable(enabled = false, onClick = {}),
            shape = RoundedCornerShape(30.dp),
            deepTint = true,
            rubyAccentBorder = true
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                ) {
                    DecodedPhotoImage(
                        photoId = "event_cover_$eventCode",
                        thumbBase64 = coverBase64,
                        localFilePath = null,
                        contentDescription = eventTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x33070709),
                                        Color.Transparent,
                                        Color(0xEE0D0D12)
                                    )
                                )
                            )
                    )
                    LiquidGlassSurface(
                        shape = CircleShape,
                        deepTint = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "${strings.eventCoverTag} · $eventCode",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentGlow,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LiquidGlassPill(
                        onClick = onDismiss,
                        deepTint = true,
                        contentPadding = PaddingValues(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .testTag("cover_intro_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = strings.doneButton,
                            tint = PureFrost,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = eventTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PureFrost
                    )
                    Text(
                        text = "$hostName · ${strings.expUnit(maxShots.toInt())}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("cover_intro_start_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = PureFrost
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = strings.startShootingCta,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSegmentItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = LocalBackgroundTheme.current.resolvedAccent()
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent else Color.Transparent,
        label = "mode_segment_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) PureFrost else SilverMist,
        label = "mode_segment_fg"
    )

    Row(
        modifier = Modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 48.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun DecodedPhotoImage(
    photoId: String,
    thumbBase64: String,
    localFilePath: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    imageUrl: String? = null
) {
    val context = LocalContext.current
    val accentGlow = LocalBackgroundTheme.current.resolvedAccentGlow()
    val hasLocalFile = remember(localFilePath) {
        !localFilePath.isNullOrBlank() && File(localFilePath).exists()
    }
    val hasRemoteUrl = remember(imageUrl) {
        !imageUrl.isNullOrBlank() && imageUrl.startsWith("https://", ignoreCase = true)
    }

    if (!hasLocalFile && hasRemoteUrl) {
        var retryNonce by remember(imageUrl) { mutableIntStateOf(0) }
        val request = remember(context, imageUrl, retryNonce) {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .crossfade(true)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .setParameter("retry_nonce", retryNonce)
                .build()
        }
        SubcomposeAsyncImage(
            model = request,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(GraphiteSurface),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = accentGlow,
                        strokeWidth = 2.dp
                    )
                }
            },
            error = {
                if (thumbBase64.isNotBlank()) {
                    DecodedLocalOrBase64Image(
                        photoId = photoId,
                        thumbBase64 = thumbBase64,
                        localFilePath = null,
                        contentDescription = contentDescription,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = contentScale
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(GraphiteSurface)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Retry image load",
                                onClick = { retryNonce++ }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Retry image load",
                                tint = SilverMist,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = SilverMist
                            )
                        }
                    }
                }
            }
        )
    } else {
        DecodedLocalOrBase64Image(
            photoId = photoId,
            thumbBase64 = thumbBase64,
            localFilePath = localFilePath,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    }
}

@Composable
private fun DecodedLocalOrBase64Image(
    photoId: String,
    thumbBase64: String,
    localFilePath: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val cacheKey = remember(photoId, localFilePath, thumbBase64.length) {
        PhotoBitmapCache.thumbKey(photoId, localFilePath, thumbBase64.length)
    }
    val initialCached = remember(cacheKey) { PhotoBitmapCache.get(cacheKey) }
    val imageBitmap by produceState<ImageBitmap?>(initialValue = initialCached, key1 = cacheKey) {
        if (value == null) {
            value = PhotoBitmapCache.decodeThumbnail(
                key = cacheKey,
                localFilePath = localFilePath,
                thumbBase64 = thumbBase64
            )
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap!!,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(
            modifier = modifier.background(GraphiteSurface),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0x22FFFFFF))
            )
        }
    }
}

@Composable
fun AnimatedHeartBurst(
    triggerKey: Int,
    modifier: Modifier = Modifier
) {
    val scale = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(triggerKey) {
        if (triggerKey > 0) {
            scale.snapTo(0.4f)
            alpha.snapTo(1f)
            scale.animateTo(
                targetValue = 1.25f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
            alpha.animateTo(0f)
        }
    }

    if (alpha.value > 0.01f) {
        val accentGlow = LocalBackgroundTheme.current.resolvedAccentGlow()
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = accentGlow,
            modifier = modifier
                .size(72.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
        )
    }
}

@Composable
fun QrCodeMatrix(
    content: String,
    sizeDp: Dp = 180.dp,
    modifier: Modifier = Modifier
) {
    val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = content) {
        value = withContext(Dispatchers.Default) {
            try {
                val hints = mapOf(EncodeHintType.MARGIN to 1)
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 420, 420, hints)
                val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
                for (x in 0 until matrix.width) {
                    for (y in 0 until matrix.height) {
                        bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                }
                bmp
            } catch (_: Exception) {
                null
            }
        }
    }

    Surface(
        modifier = modifier.size(sizeDp),
        shape = RoundedCornerShape(18.dp),
        color = PureFrost,
        border = BorderStroke(1.dp, GlassHighlightTop)
    ) {
        if (qrBitmap != null) {
            Image(
                bitmap = qrBitmap!!.asImageBitmap(),
                contentDescription = "QR code for event $content",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBlack)
            )
        }
    }
}
