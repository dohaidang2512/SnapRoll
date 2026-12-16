package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.ShotUploadStatus
import com.example.data.model.EventDoc
import com.example.data.model.FilmPreset
import com.example.data.model.GalleryFilter
import com.example.data.model.GalleryPhotoItem
import com.example.data.model.GallerySort
import com.example.media.ExportProgress
import com.example.ui.components.AnimatedHeartBurst
import com.example.ui.components.DecodedPhotoImage
import com.example.ui.components.EventStartCoverOverlay
import com.example.ui.components.FloatingModeToggle
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberPending
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EditableThemeBackground
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist
import com.example.viewmodel.ActiveTab
import com.example.viewmodel.GalleryUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedGalleryScreen(
    event: EventDoc?,
    isHost: Boolean,
    galleryState: GalleryUiState,
    items: List<GalleryPhotoItem>,
    likedPhotoIds: Set<String>,
    shotsTaken: Int,
    maxShots: Int,
    isSelectionMode: Boolean,
    selectedPhotoIds: Set<String>,
    downloadProgress: ExportProgress?,
    showCoverIntro: Boolean,
    onDismissCoverIntro: () -> Unit,
    onReopenCoverIntro: () -> Unit,
    onSelectFilter: (GalleryFilter) -> Unit,
    onSelectSort: (GallerySort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPhotoClick: (GalleryPhotoItem) -> Unit,
    onLikePhoto: (GalleryPhotoItem) -> Unit,
    onToggleSelectionMode: (Boolean?) -> Unit,
    onTogglePhotoSelected: (String) -> Unit,
    onSelectAllPhotos: () -> Unit,
    onDownloadSelectedToGallery: () -> Unit,
    onExportSelectedToZip: (Uri) -> Unit,
    onOpenQrPass: () -> Unit,
    onOpenDriveCloud: () -> Unit,
    onOpenHostConsole: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenGeminiStudio: () -> Unit,
    onSelectTab: (ActiveTab) -> Unit,
    onExitEvent: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    var showCenterTools by remember { mutableStateOf(false) }
    var pendingDownloadAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Always continue with download even if user denies notification permission
        val action = pendingDownloadAction
        pendingDownloadAction = null
        action?.invoke()
    }

    val createSelectedZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            onExportSelectedToZip(uri)
        }
    }

    fun runWithDownloadNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingDownloadAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    // Live 1-second clock for Scheduled "Film Development" countdown
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(event?.revealMode, event?.revealAtEpochMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val isDevelopingLocked = event?.isCurrentlyDeveloping(nowMs) == true

    EditableThemeBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Minimal Clean Top Header Bar (all action/filter button tags live in the Center Button Hub!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    LiquidGlassPill(
                        onClick = {
                            if (isSelectionMode) {
                                onToggleSelectionMode(false)
                            } else {
                                onExitEvent()
                            }
                        },
                        deepTint = true,
                        modifier = Modifier.testTag("gallery_back_button"),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isSelectionMode) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = PureFrost,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isSelectionMode) {
                                strings.selectedCountLabel(selectedPhotoIds.size)
                            } else {
                                event?.title ?: strings.sharedGalleryFallback
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isSelectionMode) accentGlow else PureFrost,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${event?.eventCode ?: ""} · ${strings.framesCount(event?.totalPhotosCount ?: items.size.toLong())} · $shotsTaken/$maxShots",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Active filter/sort status indicator pill
                if (!isDevelopingLocked && !isSelectionMode) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        deepTint = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val filterLabel = if (galleryState.filter == GalleryFilter.ALL_GUESTS) {
                            strings.allGuests
                        } else {
                            strings.myRoll
                        }
                        Text(
                            text = filterLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = QuartzAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Live In-App Download Progress Banner (paired with Android System Notification)
            AnimatedVisibility(visible = downloadProgress != null) {
                downloadProgress?.let { progress ->
                    val fraction = if (progress.total > 0) {
                        (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        deepTint = true,
                        rubyAccentBorder = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = progress.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PureFrost,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${progress.completed}/${progress.total}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentGlow
                                )
                            }
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = accent,
                                trackColor = GraphiteSurface
                            )
                        }
                    }
                }
            }

            if (isDevelopingLocked) {
                DarkroomDevelopingState(
                    event = event!!,
                    remainingMs = (event.revealAtEpochMs - nowMs).coerceAtLeast(0L),
                    isHost = isHost,
                    onOpenHostConsole = onOpenHostConsole,
                    onBackToCamera = { onSelectTab(ActiveTab.CAMERA) }
                )
            } else {
                if (!galleryState.errorMessage.isNullOrBlank()) {
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Text(
                            text = galleryState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonError
                        )
                    }
                }

                if (galleryState.isLoadingFirstPage && items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = accent)
                    }
                } else if (items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp),
                            shape = RoundedCornerShape(26.dp),
                            deepTint = true,
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    tint = accentGlow,
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    text = if (galleryState.filter == GalleryFilter.MY_ROLL) {
                                        strings.emptyMyRollTitle
                                    } else {
                                        strings.emptyAllGuestsTitle
                                    },
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = PureFrost
                                )
                                Text(
                                    text = strings.emptyGalleryBody,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SilverMist
                                )
                                Button(
                                    onClick = { onSelectTab(ActiveTab.CAMERA) },
                                    modifier = Modifier.height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                                ) {
                                    Text(strings.openViewfinder, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    // Responsive Adaptive Grid (2 cols phone, 3-4 cols tablet/foldable)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val columns = when {
                            maxWidth >= 900.dp -> 4
                            maxWidth >= 600.dp -> 3
                            else -> 2
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 8.dp,
                                bottom = 128.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(items, key = { it.photoId }) { item ->
                                val isSelected = selectedPhotoIds.contains(item.photoId)
                                SharedGalleryPhotoCard(
                                    item = item,
                                    isLiked = likedPhotoIds.contains(item.photoId),
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    onTap = {
                                        if (isSelectionMode) {
                                            onTogglePhotoSelected(item.photoId)
                                        } else {
                                            showCenterTools = false
                                            onPhotoClick(item)
                                        }
                                    },
                                    onLongPress = {
                                        showCenterTools = false
                                        onTogglePhotoSelected(item.photoId)
                                    },
                                    onLikeToggle = { onLikePhoto(item) }
                                )
                            }

                            if (galleryState.hasMore) {
                                item(span = { GridItemSpan(columns) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (galleryState.isLoadingMore) {
                                            CircularProgressIndicator(
                                                color = accent,
                                                modifier = Modifier.size(28.dp),
                                                strokeWidth = 2.5.dp
                                            )
                                        } else {
                                            OutlinedButton(
                                                onClick = onLoadMore,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("gallery_load_more_button"),
                                                shape = CircleShape,
                                                border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                                            ) {
                                                Text(
                                                    text = strings.loadMoreFrames,
                                                    style = MaterialTheme.typography.labelLarge,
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
        }

        // Bottom Center Controls: Either Multi-Select Download Bar OR Expandable Center Hub + Floating Mode Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSelectionMode) {
                // Multi-Select Download Floating Liquid Glass Bar
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp)
                        .padding(horizontal = 16.dp),
                    shape = CircleShape,
                    deepTint = true,
                    rubyAccentBorder = true,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassPill(
                            onClick = onSelectAllPhotos,
                            modifier = Modifier.testTag("gallery_select_all_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.SelectAll, contentDescription = strings.selectAllAction, tint = PureFrost, modifier = Modifier.size(16.dp))
                                Text(strings.selectAllAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassPill(
                                onClick = {
                                    runWithDownloadNotificationPermission {
                                        onDownloadSelectedToGallery()
                                    }
                                },
                                enabled = selectedPhotoIds.isNotEmpty() && downloadProgress == null,
                                selected = selectedPhotoIds.isNotEmpty(),
                                modifier = Modifier.testTag("gallery_download_selected_button"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = strings.downloadGalleryShort, tint = PureFrost, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "${strings.downloadGalleryShort} (${selectedPhotoIds.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PureFrost,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            LiquidGlassPill(
                                onClick = {
                                    runWithDownloadNotificationPermission {
                                        createSelectedZipLauncher.launch(
                                            "SnapRoll_${event?.eventCode ?: "EVENT"}_selected.zip"
                                        )
                                    }
                                },
                                enabled = selectedPhotoIds.isNotEmpty() && downloadProgress == null,
                                modifier = Modifier.testTag("gallery_zip_selected_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.FolderZip, contentDescription = strings.downloadZipShort, tint = QuartzAmber, modifier = Modifier.size(16.dp))
                                    Text(strings.downloadZipShort, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                }
                            }
                        }
                    }
                }
            } else {
                // Expandable Center Button Tag Hub (consolidates ALL gallery button tags!)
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
                            if (!isDevelopingLocked) {
                                // Filter Tags (All Guests / My Roll)
                                GalleryFilter.entries.forEach { filter ->
                                    val selected = galleryState.filter == filter
                                    val filterText = when (filter) {
                                        GalleryFilter.ALL_GUESTS -> strings.allGuests
                                        GalleryFilter.MY_ROLL -> strings.myRoll
                                    }
                                    LiquidGlassPill(
                                        onClick = { onSelectFilter(filter) },
                                        selected = selected,
                                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = filterText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) PureFrost else SilverMist,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }

                                // Sort Tag
                                val nextSort = if (galleryState.sort == GallerySort.NEWEST) GallerySort.MOST_LIKED else GallerySort.NEWEST
                                val sortText = if (galleryState.sort == GallerySort.NEWEST) strings.sortNewest else strings.sortMostLiked
                                LiquidGlassPill(
                                    onClick = { onSelectSort(nextSort) },
                                    modifier = Modifier.testTag("sort_toggle_pill"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Filled.SwapVert, contentDescription = null, tint = QuartzAmber, modifier = Modifier.size(15.dp))
                                        Text(text = sortText, style = MaterialTheme.typography.labelSmall, color = QuartzAmber)
                                    }
                                }

                                // Multi-Select Download Tag
                                LiquidGlassPill(
                                    onClick = {
                                        showCenterTools = false
                                        onToggleSelectionMode(true)
                                    },
                                    enabled = items.isNotEmpty(),
                                    modifier = Modifier.testTag("gallery_select_photos_pill"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Filled.Checklist, contentDescription = strings.selectPhotosAction, tint = accentGlow, modifier = Modifier.size(15.dp))
                                        Text(text = strings.selectPhotosAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                    }
                                }

                                // Refresh Tag
                                LiquidGlassPill(
                                    onClick = {
                                        showCenterTools = false
                                        onRefresh()
                                    },
                                    modifier = Modifier.testTag("gallery_refresh_pill"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = strings.refreshGalleryAction, tint = PureFrost, modifier = Modifier.size(15.dp))
                                        Text(text = strings.refreshGalleryAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                    }
                                }
                            }

                            // QR Web Pass Tag
                            LiquidGlassPill(
                                onClick = {
                                    showCenterTools = false
                                    onOpenQrPass()
                                },
                                modifier = Modifier.testTag("gallery_qr_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.QrCode2, contentDescription = stringResource(R.string.cd_event_qr), tint = PureFrost, modifier = Modifier.size(15.dp))
                                    Text(text = event?.eventCode ?: "QR", style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                }
                            }

                            // Google Drive Permanent Cloud Tag
                            LiquidGlassPill(
                                onClick = {
                                    showCenterTools = false
                                    onOpenDriveCloud()
                                },
                                modifier = Modifier.testTag("gallery_drive_cloud_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddToDrive,
                                        contentDescription = strings.driveCloudTag,
                                        tint = Color(0xFF34D399),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(text = strings.driveCloudTag, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                }
                            }

                            // Gemini AI Darkroom Studio Tag
                            LiquidGlassPill(
                                onClick = {
                                    showCenterTools = false
                                    onOpenGeminiStudio()
                                },
                                selected = true,
                                modifier = Modifier.testTag("gallery_gemini_button"),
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
                                modifier = Modifier.testTag("gallery_theme_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.Palette, contentDescription = strings.appearanceTitle, tint = accentGlow, modifier = Modifier.size(15.dp))
                                    Text(text = strings.appearanceTitle, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                }
                            }

                            // View Event Start Cover Tag
                            if (!event?.coverBase64.isNullOrBlank()) {
                                LiquidGlassPill(
                                    onClick = {
                                        showCenterTools = false
                                        onReopenCoverIntro()
                                    },
                                    modifier = Modifier.testTag("gallery_view_cover_pill"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = strings.viewCoverAction, tint = QuartzAmber, modifier = Modifier.size(15.dp))
                                        Text(text = strings.viewCoverAction, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                                    }
                                }
                            }

                            // Host Console Tag
                            if (isHost) {
                                LiquidGlassPill(
                                    onClick = {
                                        showCenterTools = false
                                        onOpenHostConsole()
                                    },
                                    selected = true,
                                    modifier = Modifier.testTag("gallery_host_console_button"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = stringResource(R.string.cd_host_console), tint = accentGlow, modifier = Modifier.size(15.dp))
                                        Text(text = strings.hostControls, style = MaterialTheme.typography.labelSmall, color = PureFrost, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Floating Center Dock: [Camera] (Center Tools Hub Button) [Gallery]
                FloatingModeToggle(
                    activeTab = ActiveTab.GALLERY,
                    onSelectTab = { tab ->
                        showCenterTools = false
                        onSelectTab(tab)
                    },
                    centerToolsExpanded = showCenterTools,
                    onToggleCenterTools = { showCenterTools = !showCenterTools }
                )
            }
        }

        // Event Start Cover Splash Overlay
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
}

@Composable
private fun SharedGalleryPhotoCard(
    item: GalleryPhotoItem,
    isLiked: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onLikeToggle: () -> Unit
) {
    var burstCounter by remember { mutableIntStateOf(0) }
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    LiquidGlassSurface(
        shape = RoundedCornerShape(20.dp),
        rubyAccentBorder = isSelected,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, accentGlow, RoundedCornerShape(20.dp))
                } else Modifier
            )
            .testTag("gallery_photo_card_${item.photoId}")
            .pointerInput(item.photoId, isLiked, isSelectionMode) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                    onDoubleTap = {
                        if (isSelectionMode) {
                            onTap()
                        } else {
                            burstCounter++
                            if (!isLiked) {
                                onLikeToggle()
                            }
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.8f)
        ) {
            DecodedPhotoImage(
                photoId = item.photoId,
                thumbBase64 = item.thumbBase64,
                localFilePath = item.localThumbPath,
                contentDescription = "Film frame ${item.shotNumber} by ${item.guestName}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Dim scrim when selected
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(accent.copy(alpha = 0.22f))
                )
            }

            // Bottom Legibility Scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xD9070709))
                        )
                    )
            )

            // Selection Checkmark Badge (top-left) when in selection mode
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) accent else Color(0x99070709)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "Selected" else "Not selected",
                        tint = PureFrost,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else if (item.uploadStatus != ShotUploadStatus.UPLOADED) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    deepTint = true,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudUpload,
                            contentDescription = "Uploading frame",
                            tint = AmberPending,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = strings.queuedBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberPending
                        )
                    }
                }
            }

            // Film Stock Badge (top right)
            LiquidGlassSurface(
                shape = CircleShape,
                deepTint = true,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Text(
                    text = "#${item.shotNumber.toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PureFrost
                )
            }

            // Center Double-Tap Ruby Heart Burst
            AnimatedHeartBurst(
                triggerKey = burstCounter,
                modifier = Modifier.align(Alignment.Center)
            )

            // Bottom Guest Name + Floating Glass Heart Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.guestName,
                        style = MaterialTheme.typography.labelLarge,
                        color = PureFrost,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.preset == FilmPreset.NO_FILTER) strings.noFilterLabel else item.preset.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverMist,
                        maxLines = 1
                    )
                }

                if (!isSelectionMode) {
                    LiquidGlassPill(
                        onClick = {
                            if (!isLiked) burstCounter++
                            onLikeToggle()
                        },
                        selected = isLiked,
                        deepTint = true,
                        modifier = Modifier.testTag("like_button_${item.photoId}"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_like_photo),
                                tint = if (isLiked) accentGlow else PureFrost,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = item.likeCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = PureFrost
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkroomDevelopingState(
    event: EventDoc,
    remainingMs: Long,
    isHost: Boolean,
    onOpenHostConsole: () -> Unit,
    onBackToCamera: () -> Unit
) {
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    val totalSec = (remainingMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    val countdownText = String.format("%02d:%02d:%02d", hours, minutes, seconds)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .padding(bottom = 84.dp),
            shape = RoundedCornerShape(30.dp),
            deepTint = true,
            rubyAccentBorder = true
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                ) {
                    if (event.coverBase64.isNotBlank()) {
                        DecodedPhotoImage(
                            photoId = "darkroom_cover_${event.eventCode}",
                            thumbBase64 = event.coverBase64,
                            localFilePath = null,
                            contentDescription = event.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_darkroom_developing_1797351271797),
                            contentDescription = stringResource(R.string.cd_darkroom_art),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x33070709), Color(0xE60D0D12))
                                )
                            )
                    )
                    LiquidGlassSurface(
                        shape = CircleShape,
                        deepTint = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = QuartzAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = strings.framesInLab(event.totalPhotosCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = QuartzAmber
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.developingTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PureFrost
                    )
                    Text(
                        text = countdownText,
                        style = MaterialTheme.typography.displayLarge,
                        color = accentGlow
                    )
                    Text(
                        text = strings.developingSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onBackToCamera,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                        ) {
                            Text(strings.keepShooting, fontWeight = FontWeight.Bold)
                        }
                        if (isHost) {
                            OutlinedButton(
                                onClick = onOpenHostConsole,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("darkroom_host_unlock_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, QuartzAmber)
                            ) {
                                Text(strings.hostControls, color = QuartzAmber, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
