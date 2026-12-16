package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.DriveImageItem
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SmokedCarbon
import com.example.viewmodel.DriveCloudUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleDriveCloudSheet(
    eventTitle: String,
    eventCode: String,
    driveState: DriveCloudUiState,
    onConnectDrive: () -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onBackupRollToDrive: () -> Unit,
    onRefreshDrivePhotos: () -> Unit,
    onImportDrivePhotoToWeb: (DriveImageItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    LaunchedEffect(driveState.isConnected) {
        if (driveState.isConnected && driveState.driveImages.isEmpty() && !driveState.isLoadingImages) {
            onRefreshDrivePhotos()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SmokedCarbon,
        contentColor = PureFrost
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddToDrive,
                                contentDescription = strings.driveCloudTitle,
                                tint = accentGlow,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = strings.driveCloudTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = PureFrost
                            )
                            Text(
                                text = "$eventTitle · $eventCode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (driveState.isConnected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(EmeraldSync.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = EmeraldSync,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = strings.driveConnectedBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSync,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = strings.driveCloudSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
            }

            if (!driveState.statusMessage.isNullOrBlank()) {
                item {
                    Text(
                        text = driveState.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = QuartzAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(QuartzAmber.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Connect / Auto-backup Card
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    rubyAccentBorder = driveState.isConnected,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!driveState.isConnected) {
                            Button(
                                onClick = onConnectDrive,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("drive_connect_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                            ) {
                                Icon(Icons.Filled.AddToDrive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(strings.driveConnectAction, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = strings.driveAutoBackupLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PureFrost
                                    )
                                    Text(
                                        text = strings.driveAutoBackupHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SilverMist
                                    )
                                }
                                Switch(
                                    checked = driveState.autoBackupEnabled,
                                    onCheckedChange = onToggleAutoBackup,
                                    modifier = Modifier.testTag("drive_auto_backup_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PureFrost,
                                        checkedTrackColor = accent
                                    )
                                )
                            }

                            if (driveState.backupProgress != null) {
                                val pct = if (driveState.backupProgress.total > 0) {
                                    driveState.backupProgress.completed.toFloat() / driveState.backupProgress.total.toFloat()
                                } else 0f
                                Text(
                                    text = driveState.backupProgress.label,
                                    style = MaterialTheme.typography.bodySmall,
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onBackupRollToDrive,
                                    enabled = driveState.backupProgress == null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("drive_backup_roll_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.driveBackupRollAction, style = MaterialTheme.typography.labelLarge)
                                }

                                if (!driveState.lastFolderUrl.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(driveState.lastFolderUrl))
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("drive_open_folder_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ChromeOutline)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = strings.driveOpenFolderAction,
                                            tint = PureFrost,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Upload from Google Drive to Web Roll section
            if (driveState.isConnected) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.driveUploadToWebTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = PureFrost
                            )
                            Text(
                                text = strings.driveUploadToWebHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist
                            )
                        }
                        OutlinedButton(
                            onClick = onRefreshDrivePhotos,
                            enabled = !driveState.isLoadingImages,
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("drive_refresh_photos_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ChromeOutline),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = strings.refreshGalleryAction, tint = PureFrost, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (driveState.isLoadingImages) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent, modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (driveState.driveImages.isEmpty()) {
                    item {
                        Text(
                            text = strings.driveEmptyPhotosHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(driveState.driveImages, key = { it.id }) { file ->
                        val isImporting = driveState.importingFileId == file.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(GraphiteSurface)
                                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PhotoLibrary,
                                    contentDescription = null,
                                    tint = accentGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PureFrost,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = file.createdTime.take(10).ifBlank { "Google Drive" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SilverMist
                                )
                            }
                            Button(
                                onClick = { onImportDrivePhotoToWeb(file) },
                                enabled = driveState.importingFileId == null,
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("drive_import_${file.id}"),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
                            ) {
                                if (isImporting) {
                                    CircularProgressIndicator(
                                        color = PureFrost,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = strings.driveUploadSingleAction,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
