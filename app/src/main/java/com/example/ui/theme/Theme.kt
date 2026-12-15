package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor

val SnapRollShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun SnapRollTheme(
    backgroundTheme: BackgroundThemeConfig = BackgroundThemeConfig(),
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val dynamicAccent = backgroundTheme.resolvedAccent()
    val colorScheme = darkColorScheme(
        primary = dynamicAccent,
        onPrimary = if (backgroundTheme.preset == BackgroundThemePreset.MONOCHROME_NOIR && !backgroundTheme.useCustomHue) ObsidianBlack else PureFrost,
        primaryContainer = dynamicAccent.copy(alpha = 0.22f),
        onPrimaryContainer = PureFrost,
        secondary = QuartzAmber,
        onSecondary = ObsidianBlack,
        secondaryContainer = QuartzAmberSoft,
        onSecondaryContainer = PureFrost,
        tertiary = SilverMist,
        onTertiary = ObsidianBlack,
        background = backgroundTheme.resolvedBottomColor(),
        onBackground = PureFrost,
        surface = SmokedCarbon,
        onSurface = PureFrost,
        surfaceVariant = GraphiteSurface,
        onSurfaceVariant = SilverMist,
        surfaceContainerLowest = ObsidianBlack,
        surfaceContainerLow = SmokedCarbon,
        surfaceContainer = GraphiteSurface,
        surfaceContainerHigh = GraphiteElevated,
        outline = ChromeOutline,
        outlineVariant = GlassHighlightBottom,
        error = CrimsonError,
        onError = ObsidianBlack
    )

    CompositionLocalProvider(
        LocalBackgroundTheme provides backgroundTheme,
        LocalAppStrings provides stringsFor(language)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SnapRollTypography,
            shapes = SnapRollShapes,
            content = content
        )
    }
}
