package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.BackgroundThemeConfig
import com.example.ui.theme.BackgroundThemePrefs
import com.example.ui.theme.BackgroundThemePreset
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.PureFrost
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SmokedCarbon
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeAndLanguageSheet(
    themeConfig: BackgroundThemeConfig,
    language: AppLanguage,
    onUpdateTheme: (BackgroundThemeConfig) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val accent = themeConfig.resolvedAccent()
    val accentGlow = themeConfig.resolvedAccentGlow()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = BackgroundThemePrefs.importCustomBackgroundPhoto(context, uri)
                if (savedPath != null) {
                    onUpdateTheme(themeConfig.copy(customImagePath = savedPath))
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SmokedCarbon,
        contentColor = PureFrost
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        tint = accentGlow,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.appearanceTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PureFrost
                    )
                }
                LiquidGlassPill(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("theme_sheet_close_button"),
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

            // 1. Language Switcher (English / Tiếng Việt)
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            tint = accentGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.languageSection,
                            style = MaterialTheme.typography.titleMedium,
                            color = PureFrost
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppLanguage.entries.forEach { langOption ->
                            val selected = language == langOption
                            LiquidGlassPill(
                                onClick = { onSelectLanguage(langOption) },
                                selected = selected,
                                deepTint = selected,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lang_option_${langOption.code}"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = accentGlow,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                    }
                                    Text(
                                        text = langOption.nativeLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) PureFrost else SilverMist,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Background Theme Presets
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.backgroundPresetSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = PureFrost
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(BackgroundThemePreset.entries) { preset ->
                        val isSelected = !themeConfig.useCustomHue && themeConfig.preset == preset
                        val label = if (language == AppLanguage.VIETNAMESE) preset.displayNameVi else preset.displayNameEn
                        Column(
                            modifier = Modifier
                                .testTag("bg_preset_${preset.name.lowercase()}")
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(preset.bgTop, preset.bgBottom)
                                    )
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) preset.accentGlow else Color(0x33FFFFFF),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable {
                                    onUpdateTheme(
                                        themeConfig.copy(
                                            preset = preset,
                                            customHue = preset.defaultHue,
                                            useCustomHue = false
                                        )
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(preset.accentGlow, preset.accent)
                                        )
                                    )
                                    .border(1.dp, Color(0x66FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = PureFrost,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = PureFrost
                            )
                        }
                    }
                }
            }

            // 3. Fine-Tune Custom Hue & Ambient Glow
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.customColorsSection,
                        style = MaterialTheme.typography.titleMedium,
                        color = PureFrost
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.accentHueLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = SilverMist
                            )
                            Text(
                                text = "${themeConfig.customHue.toInt()}°",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentGlow
                            )
                        }
                        Slider(
                            value = themeConfig.customHue,
                            onValueChange = { hue ->
                                onUpdateTheme(
                                    themeConfig.copy(
                                        customHue = hue,
                                        useCustomHue = true
                                    )
                                )
                            },
                            valueRange = 0f..360f,
                            modifier = Modifier.testTag("theme_hue_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = accentGlow,
                                activeTrackColor = accent,
                                inactiveTrackColor = GraphiteSurface
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.glowIntensityLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = SilverMist
                            )
                            Text(
                                text = "${(themeConfig.glowIntensity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentGlow
                            )
                        }
                        Slider(
                            value = themeConfig.glowIntensity,
                            onValueChange = { glow ->
                                onUpdateTheme(themeConfig.copy(glowIntensity = glow))
                            },
                            valueRange = 0.05f..0.85f,
                            modifier = Modifier.testTag("theme_glow_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = accentGlow,
                                activeTrackColor = accent,
                                inactiveTrackColor = GraphiteSurface
                            )
                        )
                    }
                }
            }

            // 4. Custom Background Photo (Zero-Permission Photo Picker)
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.backgroundPhotoSection,
                        style = MaterialTheme.typography.titleMedium,
                        color = PureFrost
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_custom_bg_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = PureFrost
                            )
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(strings.pickBackgroundPhoto, fontWeight = FontWeight.Bold)
                        }

                        if (!themeConfig.customImagePath.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { File(themeConfig.customImagePath).delete() }
                                    onUpdateTheme(themeConfig.copy(customImagePath = null))
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("clear_custom_bg_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ChromeOutline)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = PureFrost, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(strings.clearBackgroundPhoto, color = PureFrost)
                            }
                        }
                    }

                    if (!themeConfig.customImagePath.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.photoDimmingLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SilverMist
                                )
                                Text(
                                    text = "${(themeConfig.imageVeilAlpha * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentGlow
                                )
                            }
                            Slider(
                                value = themeConfig.imageVeilAlpha,
                                onValueChange = { veil ->
                                    onUpdateTheme(themeConfig.copy(imageVeilAlpha = veil))
                                },
                                valueRange = 0.25f..0.92f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accentGlow,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = GraphiteSurface
                                )
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("theme_sheet_done_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = PureFrost)
            ) {
                Text(strings.doneButton, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}
