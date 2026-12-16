package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared thread-safe in-memory ImageBitmap LRU cache + bounded disk cache for full-resolution
 * photos. Eliminates repeated Base64/JPEG decoding on scroll/recomposition and prevents main-thread
 * UI jank when opening the Lightbox or navigating between screens.
 */
object PhotoBitmapCache {

    private val maxCacheKb: Int = run {
        val maxMemKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxMemKb / 8).coerceIn(16 * 1024, 48 * 1024)
    }

    private val imageCache = object : LruCache<String, ImageBitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            // Estimate decoded pixel size in KB (~2 bytes/px for RGB_565, ~4 bytes/px for ARGB_8888)
            val bytesPerPx = if (key.startsWith("thumb:") || key.startsWith("bg:")) 2 else 4
            return ((value.width.toLong() * value.height.toLong() * bytesPerPx) / 1024L)
                .toInt()
                .coerceAtLeast(1)
        }
    }

    fun get(key: String): ImageBitmap? = imageCache.get(key)

    fun put(key: String, bitmap: ImageBitmap) {
        imageCache.put(key, bitmap)
    }

    fun thumbKey(photoId: String, localFilePath: String?, thumbLen: Int): String =
        "thumb:$photoId:${localFilePath.orEmpty().hashCode()}:$thumbLen"

    fun fullKey(photoId: String, byteSize: Int): String =
        "full:$photoId:$byteSize"

    fun bgKey(path: String, lastModified: Long): String =
        "bg:${path.hashCode()}:$lastModified"

    suspend fun decodeThumbnail(
        key: String,
        localFilePath: String?,
        thumbBase64: String
    ): ImageBitmap? {
        imageCache.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            imageCache.get(key)?.let { return@withContext it }
            try {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp: Bitmap? = when {
                    !localFilePath.isNullOrBlank() && File(localFilePath).exists() ->
                        BitmapFactory.decodeFile(localFilePath, opts)
                    thumbBase64.isNotBlank() -> {
                        val bytes = Base64.decode(thumbBase64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    }
                    else -> null
                }
                bmp?.asImageBitmap()?.also { imageCache.put(key, it) }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun decodeFullImage(
        key: String,
        bytes: ByteArray
    ): ImageBitmap? {
        imageCache.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            imageCache.get(key)?.let { return@withContext it }
            try {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    ?.asImageBitmap()
                    ?.also { imageCache.put(key, it) }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun decodeBackground(path: String): ImageBitmap? {
        val f = File(path)
        if (!f.exists()) return null
        val key = bgKey(path, f.lastModified())
        imageCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            imageCache.get(key)?.let { return@withContext it }
            try {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(f.absolutePath, opts)
                    ?.asImageBitmap()
                    ?.also { imageCache.put(key, it) }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun readDiskFullBytes(context: Context, photoId: String): ByteArray? =
        withContext(Dispatchers.IO) {
            try {
                val file = diskFullFile(context, photoId)
                if (file.exists() && file.length() > 0L) {
                    file.setLastModified(System.currentTimeMillis())
                    file.readBytes()
                } else null
            } catch (_: Exception) {
                null
            }
        }

    suspend fun writeDiskFullBytes(context: Context, photoId: String, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "snaproll_full_cache").apply { mkdirs() }
                val file = File(dir, "${sanitizePhotoId(photoId)}.jpg")
                file.writeBytes(bytes)
                pruneDiskCacheIfNeeded(dir, maxFiles = 60)
            } catch (_: Exception) {
                // Best-effort cache
            }
        }
    }

    private fun diskFullFile(context: Context, photoId: String): File {
        val dir = File(context.cacheDir, "snaproll_full_cache")
        return File(dir, "${sanitizePhotoId(photoId)}.jpg")
    }

    private fun sanitizePhotoId(photoId: String): String =
        photoId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)

    private fun pruneDiskCacheIfNeeded(dir: File, maxFiles: Int) {
        val files = dir.listFiles() ?: return
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxFiles)
            .forEach { runCatching { it.delete() } }
    }
}
