package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraRoll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.JoinedEventRef
import com.example.data.model.RevealMode
import com.example.data.model.UiState
import com.example.ui.components.DecodedPhotoImage
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberPending
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EditableThemeBackground
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PureFrost
import com.example.ui.theme.QuartzAmber
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SmokedCarbon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventHubScreen(
    userDisplayName: String,
    joinedEventsState: UiState<List<JoinedEventRef>>,
    unsyncedCount: Int,
    isOnline: Boolean,
    isBusy: Boolean,
    deletingEventCode: String? = null,
    onJoinEvent: (code: String, nickname: String) -> Unit,
    onCreateEvent: (
        title: String,
        hostNickname: String,
        maxShots: Int,
        revealMode: RevealMode,
        revealDelayHours: Int,
        hostPin: String,
        coverUri: Uri?,
        onDone: () -> Unit
    ) -> Unit,
    onOpenJoinedEvent: (String) -> Unit,
    onDeleteEventRoll: (eventCode: String, isHost: Boolean) -> Unit,
    onOpenAppearance: () -> Unit,
    onToggleLanguage: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    var joinCode by remember { mutableStateOf("") }
    var nickname by remember(userDisplayName) {
        mutableStateOf(userDisplayName.substringBefore(" ").take(24).ifBlank { "Guest" })
    }
    var showCreateSheet by remember { mutableStateOf(false) }
    var pendingDeleteEvent by remember { mutableStateOf<JoinedEventRef?>(null) }
    var rollFilter by remember { mutableStateOf("ALL") } // ALL | HOST | GUEST
    var rollSearchQuery by remember { mutableStateOf("") }

    EditableThemeBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Identity Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(accentGlow)
                            )
                            Text(
                                text = "SNAPROLL",
                                style = MaterialTheme.typography.headlineMedium,
                                color = PureFrost
                            )
                        }
                        Text(
                            text = strings.readyToShoot(nickname.ifBlank { "Guest" }),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (unsyncedCount > 0 || !isOnline) {
                            LiquidGlassSurface(
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isOnline) Icons.Filled.CloudUpload else Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = AmberPending,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (unsyncedCount > 0) strings.queuedShort(unsyncedCount) else strings.offlineShort,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberPending
                                    )
                                }
                            }
                        }

                        LiquidGlassPill(
                            onClick = onToggleLanguage,
                            modifier = Modifier.testTag("hub_language_pill"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (strings.language == AppLanguage.VIETNAMESE) "VI" else "EN",
                                style = MaterialTheme.typography.labelSmall,
                                color = PureFrost,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        LiquidGlassPill(
                            onClick = onOpenAppearance,
                            modifier = Modifier.testTag("hub_theme_button"),
                            contentPadding = PaddingValues(11.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = strings.appearanceTitle,
                                tint = accentGlow,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .defaultMinSize(48.dp, 48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = strings.signOut,
                                tint = SilverMist
                            )
                        }
                    }
                }
            }

            // Join Event Liquid Glass Card
            item {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    shape = RoundedCornerShape(28.dp),
                    deepTint = true,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraRoll,
                                contentDescription = null,
                                tint = accentGlow,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = strings.joinEventRoll,
                                style = MaterialTheme.typography.titleLarge,
                                color = PureFrost
                            )
                        }

                        OutlinedTextField(
                            value = joinCode,
                            onValueChange = { input ->
                                joinCode = input.uppercase().filter { it.isLetterOrDigit() }.take(12)
                            },
                            label = { Text(strings.eventCodeLabel) },
                            placeholder = { Text(strings.eventCodeHint) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("join_event_code_input"),
                            colors = snapRollTextFieldColors(),
                            shape = RoundedCornerShape(14.dp)
                        )

                        OutlinedTextField(
                            value = nickname,
                            onValueChange = { nickname = it.take(30) },
                            label = { Text(strings.nicknameLabel) },
                            placeholder = { Text(strings.nicknameHint) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("join_nickname_input"),
                            colors = snapRollTextFieldColors(),
                            shape = RoundedCornerShape(14.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onJoinEvent(joinCode, nickname) },
                                enabled = !isBusy && joinCode.length >= 4 && nickname.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("join_event_button"),
                                shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = PureFrost
                                )
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = PureFrost,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text(
                                        text = strings.loadFilmRoll,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { showCreateSheet = true },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("open_host_event_sheet_button"),
                                shape = RoundedCornerShape(15.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = PureFrost,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    text = strings.hostButton,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PureFrost
                                )
                            }
                        }
                    }
                }
            }

            // Recent / Active Event Rolls Header (Unlimited Hosted & Joined)
            val allEventsList = (joinedEventsState as? UiState.Success)?.data.orEmpty()
            val hostedCount = allEventsList.count { it.role == "HOST" }
            val joinedCount = allEventsList.count { it.role != "HOST" }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.yourEventRolls,
                        style = MaterialTheme.typography.titleLarge,
                        color = PureFrost
                    )
                    Text(
                        text = if (allEventsList.isNotEmpty()) strings.unlimitedRollsTag(allEventsList.size) else strings.archiveTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentGlow
                    )
                }
            }

            if (allEventsList.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassPill(
                                onClick = { rollFilter = "ALL" },
                                selected = rollFilter == "ALL",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("hub_filter_all"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = strings.filterAllRolls(allEventsList.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PureFrost,
                                    maxLines = 1
                                )
                            }
                            LiquidGlassPill(
                                onClick = { rollFilter = "HOST" },
                                selected = rollFilter == "HOST",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("hub_filter_hosted"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = strings.filterHostedRolls(hostedCount),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PureFrost,
                                    maxLines = 1
                                )
                            }
                            LiquidGlassPill(
                                onClick = { rollFilter = "GUEST" },
                                selected = rollFilter == "GUEST",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("hub_filter_joined"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = strings.filterJoinedRolls(joinedCount),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PureFrost,
                                    maxLines = 1
                                )
                            }
                        }

                        if (allEventsList.size >= 3 || rollSearchQuery.isNotBlank()) {
                            OutlinedTextField(
                                value = rollSearchQuery,
                                onValueChange = { rollSearchQuery = it.take(40) },
                                placeholder = { Text(strings.searchRollsPlaceholder) },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = SilverMist,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (rollSearchQuery.isNotBlank()) {
                                        IconButton(onClick = { rollSearchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = strings.cancelButton,
                                                tint = SilverMist,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("hub_rolls_search_input"),
                                colors = snapRollTextFieldColors(),
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    }
                }
            }

            when (joinedEventsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 600.dp),
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            Text(
                                text = joinedEventsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonError
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val events = joinedEventsState.data
                    val needle = rollSearchQuery.trim().lowercase()
                    val filteredEvents = events.filter { item ->
                        val matchesRole = when (rollFilter) {
                            "HOST" -> item.role == "HOST"
                            "GUEST" -> item.role != "HOST"
                            else -> true
                        }
                        val matchesSearch = needle.isEmpty() ||
                            item.title.lowercase().contains(needle) ||
                            item.eventCode.lowercase().contains(needle) ||
                            item.nickname.lowercase().contains(needle)
                        matchesRole && matchesSearch
                    }
                    if (events.isEmpty()) {
                        item {
                            LiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 600.dp),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(24.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CameraRoll,
                                        contentDescription = null,
                                        tint = SilverMist,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = strings.noEventsYet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SilverMist
                                    )
                                }
                            }
                        }
                    } else if (filteredEvents.isEmpty()) {
                        item {
                            LiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 600.dp),
                                shape = RoundedCornerShape(22.dp),
                                contentPadding = PaddingValues(20.dp)
                            ) {
                                Text(
                                    text = strings.noMatchingRolls,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SilverMist
                                )
                            }
                        }
                    } else {
                        items(filteredEvents, key = { it.eventCode }) { item ->
                            JoinedEventPassCard(
                                ref = item,
                                onClick = { onOpenJoinedEvent(item.eventCode) },
                                onRequestDelete = { pendingDeleteEvent = item },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 600.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    var deleteInProgressFor by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(deletingEventCode) {
        if (deleteInProgressFor != null && deletingEventCode == null) {
            pendingDeleteEvent = null
            deleteInProgressFor = null
        }
    }

    pendingDeleteEvent?.let { target ->
        val isHost = target.role == "HOST"
        val isDeletingThis = deletingEventCode == target.eventCode
        AlertDialog(
            onDismissRequest = { if (!isDeletingThis) pendingDeleteEvent = null },
            containerColor = SmokedCarbon,
            titleContentColor = PureFrost,
            textContentColor = SilverMist,
            title = {
                Text(
                    text = if (isHost) strings.deleteEventHostTitle else strings.removeEventGuestTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = PureFrost
                )
            },
            text = {
                Text(
                    text = if (isHost) {
                        strings.deleteEventHostBody(target.title, target.eventCode)
                    } else {
                        strings.removeEventGuestBody(target.title, target.eventCode)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteEvent = null },
                    enabled = !isDeletingThis,
                    modifier = Modifier.testTag("cancel_delete_event_button")
                ) {
                    Text(strings.cancelButton, color = SilverMist)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteInProgressFor = target.eventCode
                        onDeleteEventRoll(target.eventCode, isHost)
                    },
                    enabled = !isDeletingThis && deletingEventCode == null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = PureFrost
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_delete_event_button")
                ) {
                    if (isDeletingThis) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = PureFrost,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(strings.deletingEventLabel, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = if (isHost) strings.deleteEventAction else strings.removeRollAction,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        )
    }

    if (showCreateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            sheetState = sheetState,
            containerColor = SmokedCarbon,
            contentColor = PureFrost
        ) {
            HostCreateEventSheetContent(
                defaultNickname = nickname,
                isBusy = isBusy,
                onCreate = { title, hostNick, maxShots, revealMode, delayHours, pin, coverUri ->
                    onCreateEvent(title, hostNick, maxShots, revealMode, delayHours, pin, coverUri) {
                        showCreateSheet = false
                    }
                }
            )
        }
    }
}

@Composable
private fun JoinedEventPassCard(
    ref: JoinedEventRef,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    LiquidGlassSurface(
        modifier = modifier
            .testTag("event_pass_${ref.eventCode}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        rubyAccentBorder = ref.role == "HOST",
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (ref.coverBase64.isNotBlank()) {
                DecodedPhotoImage(
                    photoId = "hub_cover_${ref.eventCode}",
                    thumbBase64 = ref.coverBase64,
                    localFilePath = null,
                    contentDescription = ref.title,
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, ChromeOutline, RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (ref.role == "HOST") accent.copy(alpha = 0.24f) else GraphiteSurface)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = ref.eventCode,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ref.role == "HOST") accentGlow else PureFrost,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (ref.role == "HOST") {
                        Text(
                            text = strings.hostBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = QuartzAmber
                        )
                    }
                }
                Text(
                    text = ref.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = PureFrost
                )
                Text(
                    text = strings.shootingAs(ref.nickname),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
            }
            IconButton(
                onClick = onRequestDelete,
                modifier = Modifier
                    .defaultMinSize(48.dp, 48.dp)
                    .testTag("delete_event_roll_${ref.eventCode}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = if (ref.role == "HOST") strings.deleteEventAction else strings.removeRollAction,
                    tint = CrimsonError.copy(alpha = 0.88f)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open ${ref.title}",
                tint = PureFrost
            )
        }
    }
}

@Composable
private fun HostCreateEventSheetContent(
    defaultNickname: String,
    isBusy: Boolean,
    onCreate: (
        title: String,
        hostNickname: String,
        maxShots: Int,
        revealMode: RevealMode,
        revealDelayHours: Int,
        hostPin: String,
        coverUri: Uri?
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    val accent = LocalBackgroundTheme.current.resolvedAccent()

    var title by remember { mutableStateOf("") }
    var hostNickname by remember { mutableStateOf(defaultNickname) }
    var maxShots by remember { mutableIntStateOf(27) }
    var revealMode by remember { mutableStateOf(RevealMode.INSTANT) }
    var revealDelayHours by remember { mutableIntStateOf(4) }
    var hostPin by remember { mutableStateOf("") }
    var selectedCoverUri by remember { mutableStateOf<Uri?>(null) }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedCoverUri = uri
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = strings.hostNewEvent,
            style = MaterialTheme.typography.headlineMedium,
            color = PureFrost
        )

        // Start Cover Picture Theme Upload (zero-permission Android Photo Picker)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = strings.eventStartCoverSection,
                style = MaterialTheme.typography.labelLarge,
                color = SilverMist
            )
            if (selectedCoverUri != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                ) {
                    AsyncImage(
                        model = selectedCoverUri,
                        contentDescription = strings.eventStartCoverSection,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassPill(
                            onClick = {
                                coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            deepTint = true,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(strings.changeEventCover, style = MaterialTheme.typography.labelSmall, color = PureFrost)
                        }
                        LiquidGlassPill(
                            onClick = { selectedCoverUri = null },
                            deepTint = true,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = strings.removeEventCover,
                                tint = CrimsonError,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("create_event_pick_cover_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(strings.pickEventCover, color = PureFrost, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(60) },
            label = { Text(strings.eventNameLabel) },
            placeholder = { Text(strings.eventNameHint) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_event_title_input"),
            colors = snapRollTextFieldColors(),
            shape = RoundedCornerShape(14.dp)
        )

        OutlinedTextField(
            value = hostNickname,
            onValueChange = { hostNickname = it.take(30) },
            label = { Text(strings.hostDisplayNameLabel) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_event_host_name_input"),
            colors = snapRollTextFieldColors(),
            shape = RoundedCornerShape(14.dp)
        )

        // Roll Size Selector (Default 27 shots)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = strings.rollSizePerGuest,
                style = MaterialTheme.typography.labelLarge,
                color = SilverMist
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(12, 24, 27, 36).forEach { count ->
                    FilterChip(
                        selected = maxShots == count,
                        onClick = { maxShots = count },
                        label = { Text(strings.expUnit(count)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = PureFrost,
                            containerColor = GraphiteSurface,
                            labelColor = SilverMist
                        )
                    )
                }
            }
        }

        // Reveal Mode Toggle (Instant vs Scheduled Film Development)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = strings.filmDevelopmentReveal,
                style = MaterialTheme.typography.labelLarge,
                color = SilverMist
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = revealMode == RevealMode.INSTANT,
                    onClick = { revealMode = RevealMode.INSTANT },
                    label = { Text(strings.instantReveal) },
                    leadingIcon = {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent,
                        selectedLabelColor = PureFrost,
                        selectedLeadingIconColor = PureFrost,
                        containerColor = GraphiteSurface,
                        labelColor = SilverMist
                    )
                )
                FilterChip(
                    selected = revealMode == RevealMode.SCHEDULED,
                    onClick = { revealMode = RevealMode.SCHEDULED },
                    label = { Text(strings.scheduledReveal) },
                    leadingIcon = {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent,
                        selectedLabelColor = PureFrost,
                        selectedLeadingIconColor = PureFrost,
                        containerColor = GraphiteSurface,
                        labelColor = SilverMist
                    )
                )
            }

            if (revealMode == RevealMode.SCHEDULED) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.unlockIn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist
                    )
                    listOf(2, 4, 8, 12).forEach { hrs ->
                        FilterChip(
                            selected = revealDelayHours == hrs,
                            onClick = { revealDelayHours = hrs },
                            label = { Text("${hrs}h") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = QuartzAmber,
                                selectedLabelColor = ObsidianBlack,
                                containerColor = GraphiteSurface,
                                labelColor = SilverMist
                            )
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = hostPin,
            onValueChange = { hostPin = it.filter(Char::isDigit).take(6) },
            label = { Text(strings.hostPinOptionalLabel) },
            placeholder = { Text(strings.hostPinOptionalHint) },
            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, tint = SilverMist) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_event_pin_input"),
            colors = snapRollTextFieldColors(),
            shape = RoundedCornerShape(14.dp)
        )

        Button(
            onClick = {
                onCreate(title, hostNickname, maxShots, revealMode, revealDelayHours, hostPin, selectedCoverUri)
            },
            enabled = !isBusy && title.isNotBlank() && hostNickname.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("create_event_submit_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = PureFrost
            )
        ) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = PureFrost, strokeWidth = 2.dp)
            } else {
                Text(
                    text = strings.launchEventRoll,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun snapRollTextFieldColors(): androidx.compose.material3.TextFieldColors {
    val bgTheme = LocalBackgroundTheme.current
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = bgTheme.resolvedAccent(),
        unfocusedBorderColor = ChromeOutline,
        focusedLabelColor = bgTheme.resolvedAccentGlow(),
        unfocusedLabelColor = SilverMist,
        cursorColor = bgTheme.resolvedAccentGlow(),
        focusedTextColor = PureFrost,
        unfocusedTextColor = PureFrost
    )
}
