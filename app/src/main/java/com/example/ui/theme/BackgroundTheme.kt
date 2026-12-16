package com.example.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.media.PhotoBitmapCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class BackgroundThemePreset(
    val displayNameEn: String,
    val displayNameVi: String,
    val bgTop: Color,
    val bgBottom: Color,
    val accent: Color,
    val accentGlow: Color,
    val defaultHue: Float
) {
    OBSIDIAN_RUBY(
        displayNameEn = "Obsidian Ruby",
        displayNameVi = "Hắc Diện Hồng Ngọc",
        bgTop = Color(0xFF16090D),
        bgBottom = Color(0xFF070709),
        accent = Color(0xFFE11D48),
        accentGlow = Color(0xFFFF2E54),
        defaultHue = 348f
    ),
    MIDNIGHT_GOLD(
        displayNameEn = "Kodak Gold",
        displayNameVi = "Vàng Phim Kodak",
        bgTop = Color(0xFF191207),
        bgBottom = Color(0xFF080705),
        accent = Color(0xFFF59E0B),
        accentGlow = Color(0xFFFBBF24),
        defaultHue = 38f
    ),
    EMERALD_FUJI(
        displayNameEn = "Fuji Emerald",
        displayNameVi = "Lục Bảo Fuji",
        bgTop = Color(0xFF061611),
        bgBottom = Color(0xFF050A08),
        accent = Color(0xFF10B981),
        accentGlow = Color(0xFF34D399),
        defaultHue = 160f
    ),
    COBALT_NIGHT(
        displayNameEn = "Cobalt Night",
        displayNameVi = "Đêm Xanh Coban",
        bgTop = Color(0xFF081022),
        bgBottom = Color(0xFF05070D),
        accent = Color(0xFF3B82F6),
        accentGlow = Color(0xFF60A5FA),
        defaultHue = 217f
    ),
    VELVET_PLUM(
        displayNameEn = "Velvet Plum",
        displayNameVi = "Tím Nhung Huyền",
        bgTop = Color(0xFF170A21),
        bgBottom = Color(0xFF08060C),
        accent = Color(0xFFA855F7),
        accentGlow = Color(0xFFC084FC),
        defaultHue = 271f
    ),
    MONOCHROME_NOIR(
        displayNameEn = "Silver Noir",
        displayNameVi = "Bạc Đơn Sắc",
        bgTop = Color(0xFF1D1D24),
        bgBottom = Color(0xFF09090C),
        accent = Color(0xFFE4E4E7),
        accentGlow = Color(0xFFFFFFFF),
        defaultHue = 0f
    );

    companion object {
        fun fromName(raw: String?): BackgroundThemePreset =
            entries.firstOrNull { it.name == raw } ?: OBSIDIAN_RUBY
    }
}

@Immutable
data class BackgroundThemeConfig(
    val preset: BackgroundThemePreset = BackgroundThemePreset.OBSIDIAN_RUBY,
    val customHue: Float = BackgroundThemePreset.OBSIDIAN_RUBY.defaultHue,
    val useCustomHue: Boolean = false,
    val glowIntensity: Float = 0.34f,
    val customImagePath: String? = null,
    val imageVeilAlpha: Float = 0.62f
) {
    fun resolvedAccent(): Color {
        if (!useCustomHue) return preset.accent
        return Color.hsl(customHue.coerceIn(0f, 360f), 0.78f, 0.52f)
    }

    fun resolvedAccentGlow(): Color {
        if (!useCustomHue) return preset.accentGlow
        return Color.hsl(customHue.coerceIn(0f, 360f), 0.90f, 0.62f)
    }

    fun resolvedTopColor(): Color {
        if (!useCustomHue) return preset.bgTop
        return Color.hsl(customHue.coerceIn(0f, 360f), 0.48f, 0.08f)
    }

    fun resolvedBottomColor(): Color {
        if (!useCustomHue) return preset.bgBottom
        return Color.hsl(customHue.coerceIn(0f, 360f), 0.30f, 0.03f)
    }
}

val LocalBackgroundTheme = compositionLocalOf { BackgroundThemeConfig() }

object BackgroundThemePrefs {
    private const val PREF_NAME = "snaproll_settings"
    private const val KEY_PRESET = "bg_preset"
    private const val KEY_CUSTOM_HUE = "bg_custom_hue"
    private const val KEY_USE_CUSTOM_HUE = "bg_use_custom_hue"
    private const val KEY_GLOW = "bg_glow_intensity"
    private const val KEY_IMAGE_PATH = "bg_image_path"
    private const val KEY_VEIL = "bg_image_veil"

    fun load(context: Context): BackgroundThemeConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val preset = BackgroundThemePreset.fromName(prefs.getString(KEY_PRESET, null))
        val imagePath = prefs.getString(KEY_IMAGE_PATH, null)?.takeIf { File(it).exists() }
        return BackgroundThemeConfig(
            preset = preset,
            customHue = prefs.getFloat(KEY_CUSTOM_HUE, preset.defaultHue),
            useCustomHue = prefs.getBoolean(KEY_USE_CUSTOM_HUE, false),
            glowIntensity = prefs.getFloat(KEY_GLOW, 0.34f).coerceIn(0.05f, 0.85f),
            customImagePath = imagePath,
            imageVeilAlpha = prefs.getFloat(KEY_VEIL, 0.62f).coerceIn(0.25f, 0.92f)
        )
    }

    fun save(context: Context, config: BackgroundThemeConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESET, config.preset.name)
            .putFloat(KEY_CUSTOM_HUE, config.customHue)
            .putBoolean(KEY_USE_CUSTOM_HUE, config.useCustomHue)
            .putFloat(KEY_GLOW, config.glowIntensity)
            .putString(KEY_IMAGE_PATH, config.customImagePath)
            .putFloat(KEY_VEIL, config.imageVeilAlpha)
            .apply()
    }

    suspend fun importCustomBackgroundPhoto(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val targetFile = File(context.filesDir, "snaproll_custom_bg.jpg")
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    val decoded = BitmapFactory.decodeStream(input) ?: return@withContext null
                    val maxEdge = 1280
                    val scale = minOf(1f, maxEdge.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
                    val finalBmp = if (scale < 0.99f) {
                        Bitmap.createScaledBitmap(
                            decoded,
                            (decoded.width * scale).toInt().coerceAtLeast(100),
                            (decoded.height * scale).toInt().coerceAtLeast(100),
                            true
                        ).also { decoded.recycle() }
                    } else decoded
                    FileOutputStream(targetFile).use { out ->
                        finalBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    finalBmp.recycle()
                }
                if (targetFile.exists()) targetFile.absolutePath else null
            } catch (_: Exception) {
                null
            }
        }

    suspend fun encodeCustomBackgroundBase64(path: String?): String =
        withContext(Dispatchers.IO) {
            if (path.isNullOrBlank()) return@withContext ""
            try {
                val file = File(path)
                if (!file.exists()) return@withContext ""
                val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext ""
                val maxEdge = 640
                val scale = minOf(1f, maxEdge.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
                val scaled = if (scale < 0.99f) {
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(64),
                        (decoded.height * scale).toInt().coerceAtLeast(64),
                        true
                    ).also { decoded.recycle() }
                } else decoded
                val baos = java.io.ByteArrayOutputStream()
                var quality = 72
                var encoded = ""
                while (quality >= 30) {
                    baos.reset()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                    if (b64.length <= 150_000) {
                        encoded = b64
                        break
                    }
                    quality -= 14
                }
                scaled.recycle()
                encoded
            } catch (_: Exception) {
                ""
            }
        }

    suspend fun saveCustomBackgroundFromBase64(context: Context, base64: String): String? =
        withContext(Dispatchers.IO) {
            if (base64.isBlank()) return@withContext null
            try {
                val raw = base64.substringAfter("base64,", base64)
                val bytes = android.util.Base64.decode(raw, android.util.Base64.DEFAULT)
                val targetFile = File(context.filesDir, "snaproll_custom_bg.jpg")
                targetFile.writeBytes(bytes)
                if (targetFile.exists()) targetFile.absolutePath else null
            } catch (_: Exception) {
                null
            }
        }
}

@Composable
fun EditableThemeBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val config = LocalBackgroundTheme.current
    val initialBg = remember(config.customImagePath) {
        config.customImagePath?.let { path ->
            val f = File(path)
            if (f.exists()) PhotoBitmapCache.get(PhotoBitmapCache.bgKey(path, f.lastModified())) else null
        }
    }
    val customBitmap by produceState<ImageBitmap?>(initialValue = initialBg, key1 = config.customImagePath) {
        value = config.customImagePath?.let { path -> PhotoBitmapCache.decodeBackground(path) }
    }

    val topColor = config.resolvedTopColor()
    val bottomColor = config.resolvedBottomColor()
    val accentGlow = config.resolvedAccentGlow()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(topColor, bottomColor, ObsidianBlack)
                )
            )
    ) {
        if (customBitmap != null) {
            Image(
                bitmap = customBitmap!!,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBlack.copy(alpha = config.imageVeilAlpha))
            )
        }

        // Ambient Liquid Glass Atmospheric Halo
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentGlow.copy(alpha = config.glowIntensity * 0.55f),
                            accentGlow.copy(alpha = config.glowIntensity * 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(180f, 160f),
                        radius = 1100f
                    )
                )
        )

        content()
    }
}
