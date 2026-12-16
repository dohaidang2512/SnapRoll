package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import com.example.data.model.FilmPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

data class ProcessedFilmResult(
    val thumbLocalPath: String,
    val fullLocalPath: String,
    val width: Int,
    val height: Int,
    val aspectRatio: Float,
    val dateStampText: String
)

object FilmProcessor {

    private const val FULL_MAX_EDGE = 1440
    private const val THUMB_WIDTH = 380
    private const val FULL_MAX_RAW_BYTES = 360_000   // Crisp 1.5K print while cutting lightbox transfer time ~35%
    private const val THUMB_MAX_RAW_BYTES = 45_000   // Compact ~30-45 KB thumbnails for instant 200-guest gallery loads

    private const val COVER_MAX_EDGE = 720
    private const val COVER_MAX_RAW_BYTES = 85_000   // Keeps Base64 safely < 120 KB (under 160 KB rule cap)

    fun currentDateStamp(): String {
        val fmt = SimpleDateFormat("yy''MM''dd", Locale.US)
        return fmt.format(Date())
    }

    suspend fun encodeCoverPhotoBase64(
        context: Context,
        sourceUri: Uri
    ): String? = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "event_cover_${System.currentTimeMillis()}.tmp")
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                tempFile.outputStream().use { out -> input.copyTo(out) }
            } ?: return@withContext null
            val bitmap = decodeOrientedBitmap(tempFile, COVER_MAX_EDGE, mirrorHorizontally = false)
            val bytes = compressUnderBudget(
                bitmap = bitmap,
                startQuality = 82,
                minQuality = 46,
                maxBytes = COVER_MAX_RAW_BYTES
            )
            bitmap.recycle()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            tempFile.delete()
        }
    }

    suspend fun processCapturedImage(
        context: Context,
        rawFile: File,
        photoId: String,
        preset: FilmPreset,
        includeDateStamp: Boolean,
        mirrorHorizontally: Boolean
    ): ProcessedFilmResult = withContext(Dispatchers.Default) {
        val decoded = decodeOrientedBitmap(rawFile, FULL_MAX_EDGE, mirrorHorizontally)
        val dateStamp = if (includeDateStamp) currentDateStamp() else ""

        val gradedFull = applyFilmLook(
            source = decoded,
            preset = preset,
            dateStampText = dateStamp
        )
        if (gradedFull !== decoded) {
            decoded.recycle()
        }

        val thumbBitmap = createThumbnailBitmap(gradedFull, THUMB_WIDTH)

        val cacheDir = File(context.filesDir, "snaproll_cache").apply { mkdirs() }
        val fullFile = File(cacheDir, "${photoId}_full.jpg")
        val thumbFile = File(cacheDir, "${photoId}_thumb.jpg")

        val fullBytes = compressUnderBudget(gradedFull, startQuality = 78, minQuality = 50, maxBytes = FULL_MAX_RAW_BYTES)
        val thumbBytes = compressUnderBudget(thumbBitmap, startQuality = 72, minQuality = 44, maxBytes = THUMB_MAX_RAW_BYTES)

        fullFile.writeBytes(fullBytes)
        thumbFile.writeBytes(thumbBytes)

        val finalWidth = gradedFull.width
        val finalHeight = gradedFull.height
        val aspectRatio = (finalWidth.toFloat() / finalHeight.toFloat()).coerceIn(0.45f, 2.2f)

        thumbBitmap.recycle()
        gradedFull.recycle()
        rawFile.delete()

        ProcessedFilmResult(
            thumbLocalPath = thumbFile.absolutePath,
            fullLocalPath = fullFile.absolutePath,
            width = finalWidth,
            height = finalHeight,
            aspectRatio = aspectRatio,
            dateStampText = dateStamp
        )
    }

    private fun decodeOrientedBitmap(
        file: File,
        maxEdge: Int,
        mirrorHorizontally: Boolean
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (longest / (sampleSize * 2) >= maxEdge) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalStateException("Failed to decode captured photo")

        val exif = try {
            ExifInterface(file.absolutePath)
        } catch (_: Exception) {
            null
        }
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (mirrorHorizontally) {
            matrix.postScale(-1f, 1f)
        }

        val oriented = if (!matrix.isIdentity) {
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                .also { if (it !== rawBitmap) rawBitmap.recycle() }
        } else {
            rawBitmap
        }

        val currentLongest = max(oriented.width, oriented.height)
        if (currentLongest <= maxEdge) return oriented

        val scale = maxEdge.toFloat() / currentLongest.toFloat()
        val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(64)
        val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(64)
        return Bitmap.createScaledBitmap(oriented, targetW, targetH, true).also {
            if (it !== oriented) oriented.recycle()
        }
    }

    private fun applyFilmLook(
        source: Bitmap,
        preset: FilmPreset,
        dateStampText: String
    ): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // 1. No-Filter (Original) mode preserves clean natural capture (optional date stamp only)
        if (preset == FilmPreset.NO_FILTER) {
            val cleanPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, 0f, 0f, cleanPaint)
            if (dateStampText.isNotBlank()) {
                drawQuartzDateStamp(canvas, width, height, dateStampText)
            }
            return output
        }

        // 1. Film LUT ColorMatrix curve
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(preset))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        // 2. Subtle analog tint / ruby halation wash
        val tintColor = when (preset) {
            FilmPreset.NO_FILTER -> Color.TRANSPARENT
            FilmPreset.WARM_GOLD -> Color.argb(20, 255, 186, 92)
            FilmPreset.CRISP_FUJI -> Color.argb(16, 40, 190, 145)
            FilmPreset.BW_RETRO -> Color.argb(14, 210, 200, 185)
            FilmPreset.RUBY_NOIR -> Color.argb(24, 225, 29, 72)
        }
        canvas.drawColor(tintColor)

        // 3. Procedural authentic 35mm film grain (fast sampled overlay)
        drawFilmGrain(canvas, width, height, intensity = if (preset == FilmPreset.BW_RETRO) 28 else 18)

        // 4. Optical disposable-lens vignette
        val radius = max(width, height) * 0.72f
        val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width / 2f,
                height / 2f,
                radius,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(95, 6, 6, 10),
                    Color.argb(165, 4, 4, 8)
                ),
                floatArrayOf(0f, 0.56f, 0.86f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)

        // 5. Classic quartz amber corner date stamp (YY'MM'DD)
        if (dateStampText.isNotBlank()) {
            drawQuartzDateStamp(canvas, width, height, dateStampText)
        }

        return output
    }

    private fun buildColorMatrix(preset: FilmPreset): ColorMatrix {
        return when (preset) {
            FilmPreset.NO_FILTER -> ColorMatrix()
            FilmPreset.WARM_GOLD -> ColorMatrix(
                floatArrayOf(
                    1.14f, 0.04f, 0.00f, 0f, 10f,
                    0.02f, 1.04f, 0.00f, 0f, 5f,
                    0.00f, 0.00f, 0.86f, 0f, -6f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            FilmPreset.CRISP_FUJI -> ColorMatrix(
                floatArrayOf(
                    0.98f, 0.00f, 0.03f, 0f, -2f,
                    0.02f, 1.11f, 0.04f, 0f, 6f,
                    0.00f, 0.05f, 1.07f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            FilmPreset.BW_RETRO -> {
                val bw = ColorMatrix().apply { setSaturation(0f) }
                val contrast = ColorMatrix(
                    floatArrayOf(
                        1.26f, 0f, 0f, 0f, -22f,
                        0f, 1.26f, 0f, 0f, -22f,
                        0f, 0f, 1.26f, 0f, -22f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                bw.postConcat(contrast)
                bw
            }
            FilmPreset.RUBY_NOIR -> {
                val sat = ColorMatrix().apply { setSaturation(0.68f) }
                val cine = ColorMatrix(
                    floatArrayOf(
                        1.16f, 0.04f, 0.00f, 0f, -4f,
                        0.00f, 0.96f, 0.02f, 0f, -8f,
                        0.02f, 0.03f, 1.04f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                sat.postConcat(cine)
                sat
            }
        }
    }

    private fun drawFilmGrain(canvas: Canvas, width: Int, height: Int, intensity: Int) {
        val tileW = 160
        val tileH = 160
        val pixels = IntArray(tileW * tileH)
        val rng = Random(System.nanoTime())
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val alpha = rng.nextInt(intensity)
            pixels[i] = Color.argb(alpha, v, v, v)
        }
        val grainTile = Bitmap.createBitmap(pixels, tileW, tileH, Bitmap.Config.ARGB_8888)
        val tilePaint = Paint().apply {
            shader = android.graphics.BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tilePaint)
        grainTile.recycle()
    }

    private fun drawQuartzDateStamp(canvas: Canvas, width: Int, height: Int, text: String) {
        val textSize = (min(width, height) * 0.042f).coerceIn(20f, 52f)
        val marginX = width * 0.055f
        val marginY = height * 0.055f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 255, 62, 20)
            this.textSize = textSize
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.14f
            textAlign = Paint.Align.RIGHT
            setShadowLayer(textSize * 0.32f, 0f, 0f, Color.argb(210, 255, 72, 16))
        }
        val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 134, 52)
            this.textSize = textSize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
            textAlign = Paint.Align.RIGHT
        }

        val x = width - marginX
        val y = height - marginY
        canvas.drawText(text, x, y, glowPaint)
        canvas.drawText(text, x, y, stampPaint)
    }

    private fun createThumbnailBitmap(full: Bitmap, targetWidth: Int): Bitmap {
        if (full.width <= targetWidth) {
            return full.copy(Bitmap.Config.ARGB_8888, false)
        }
        val scale = targetWidth.toFloat() / full.width.toFloat()
        val targetH = (full.height * scale).roundToInt().coerceAtLeast(64)
        return Bitmap.createScaledBitmap(full, targetWidth, targetH, true)
    }

    private fun compressUnderBudget(
        bitmap: Bitmap,
        startQuality: Int,
        minQuality: Int,
        maxBytes: Int
    ): ByteArray {
        var working = bitmap
        var ownsWorking = false
        val stream = ByteArrayOutputStream()
        try {
            repeat(4) {
                var quality = startQuality
                while (quality >= minQuality) {
                    stream.reset()
                    working.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                    if (stream.size() <= maxBytes) {
                        return stream.toByteArray()
                    }
                    quality -= 8
                }
                val nextW = (working.width * 0.8f).roundToInt().coerceAtLeast(160)
                val nextH = (working.height * 0.8f).roundToInt().coerceAtLeast(160)
                val scaled = Bitmap.createScaledBitmap(working, nextW, nextH, true)
                if (ownsWorking && working !== bitmap) {
                    working.recycle()
                }
                working = scaled
                ownsWorking = true
            }
            stream.reset()
            working.compress(Bitmap.CompressFormat.JPEG, minQuality, stream)
            return stream.toByteArray()
        } finally {
            if (ownsWorking && working !== bitmap) {
                working.recycle()
            }
        }
    }
}
