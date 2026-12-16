package com.example.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.example.data.model.EventPhotoDoc
import com.example.data.model.GalleryPhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportProgress(
    val completed: Int,
    val total: Int,
    val label: String
)

object ExportManager {

    private fun isWebPBytes(bytes: ByteArray): Boolean {
        return bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
    }

    private fun normalizeImageFileName(baseFileName: String, bytes: ByteArray): Pair<String, String> {
        val isWebP = isWebPBytes(bytes)
        val ext = if (isWebP) "webp" else "jpg"
        val mime = if (isWebP) "image/webp" else "image/jpeg"
        val stem = baseFileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            .replace(Regex("\\.(jpe?g|webp|png)$", RegexOption.IGNORE_CASE), "")
        return "$stem.$ext" to mime
    }

    suspend fun saveJpegToGallery(
        context: Context,
        jpegBytes: ByteArray,
        fileName: String,
        albumSubfolder: String,
        showNotification: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val notifId = if (showNotification) DownloadNotificationHelper.allocateId() else -1
        if (showNotification) {
            DownloadNotificationHelper.showProgress(
                context = context,
                notificationId = notifId,
                title = "SnapRoll Download",
                content = "Saving photo to Gallery…",
                completed = 0,
                total = 1
            )
        }
        try {
            val (safeFileName, detectedMime) = normalizeImageFileName(fileName, jpegBytes)
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, safeFileName)
                    put(MediaStore.Images.Media.MIME_TYPE, detectedMime)
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/SnapRoll/$albumSubfolder"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create MediaStore entry")

                resolver.openOutputStream(uri)?.use { out ->
                    out.write(jpegBytes)
                    out.flush()
                } ?: throw IllegalStateException("Unable to open gallery output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "SnapRoll/$albumSubfolder"
                ).apply { mkdirs() }
                FileOutputStream(File(dir, safeFileName)).use { out ->
                    out.write(jpegBytes)
                    out.flush()
                }
            }
            if (showNotification) {
                DownloadNotificationHelper.showCompleted(
                    context = context,
                    notificationId = notifId,
                    title = "Photo Saved",
                    content = "Saved to Pictures/SnapRoll/$albumSubfolder"
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (showNotification) {
                DownloadNotificationHelper.showError(
                    context = context,
                    notificationId = notifId,
                    title = "Download Failed",
                    content = e.localizedMessage ?: "Could not save photo"
                )
            }
            Result.failure(e)
        }
    }

    suspend fun exportEventZipToUri(
        context: Context,
        destinationUri: Uri,
        photos: List<EventPhotoDoc>,
        resolveFullBytes: suspend (EventPhotoDoc) -> ByteArray?,
        onProgress: (ExportProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val notifId = DownloadNotificationHelper.allocateId()
        val total = photos.size
        if (total == 0) {
            return@withContext Result.failure(IllegalStateException("No visible photos to export"))
        }
        DownloadNotificationHelper.showProgress(
            context = context,
            notificationId = notifId,
            title = "Exporting SnapRoll ZIP",
            content = "Preparing $total photos…",
            completed = 0,
            total = total
        )
        try {
            var exportedCount = 0
            context.contentResolver.openOutputStream(destinationUri)?.use { rawOut ->
                ZipOutputStream(rawOut).use { zip ->
                    photos.forEachIndexed { index, photo ->
                        val label = "Packing frame ${index + 1} of $total…"
                        onProgress(ExportProgress(completed = index, total = total, label = label))
                        DownloadNotificationHelper.showProgress(
                            context = context,
                            notificationId = notifId,
                            title = "Exporting SnapRoll ZIP",
                            content = label,
                            completed = index,
                            total = total
                        )
                        val bytes = resolveFullBytes(photo)
                            ?: photo.thumbBase64.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
                            ?: return@forEachIndexed
                        val guestSlug = photo.guestName.replace(Regex("[^a-zA-Z0-9]+"), "_").take(16)
                        val ext = if (isWebPBytes(bytes)) "webp" else "jpg"
                        val entryName = "${photo.eventCode}_${String.format("%03d", index + 1)}_${guestSlug}_shot${photo.shotNumber}.$ext"
                        zip.putNextEntry(ZipEntry(entryName))
                        zip.write(bytes)
                        zip.closeEntry()
                        exportedCount++
                    }
                    zip.finish()
                }
            } ?: throw IllegalStateException("Unable to open ZIP destination")

            onProgress(ExportProgress(total, total, "ZIP export complete"))
            DownloadNotificationHelper.showCompleted(
                context = context,
                notificationId = notifId,
                title = "ZIP Export Complete",
                content = "Exported $exportedCount full-res photos"
            )
            Result.success(exportedCount)
        } catch (e: Exception) {
            DownloadNotificationHelper.showError(
                context = context,
                notificationId = notifId,
                title = "ZIP Export Failed",
                content = e.localizedMessage ?: "Export interrupted"
            )
            Result.failure(e)
        }
    }

    suspend fun saveAllEventPhotosToGallery(
        context: Context,
        eventCode: String,
        photos: List<EventPhotoDoc>,
        resolveFullBytes: suspend (EventPhotoDoc) -> ByteArray?,
        onProgress: (ExportProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val notifId = DownloadNotificationHelper.allocateId()
        val total = photos.size
        if (total == 0) {
            return@withContext Result.failure(IllegalStateException("No visible photos to save"))
        }
        DownloadNotificationHelper.showProgress(
            context = context,
            notificationId = notifId,
            title = "Downloading Event Roll",
            content = "Saving $total photos to Gallery…",
            completed = 0,
            total = total
        )
        try {
            var savedCount = 0
            photos.forEachIndexed { index, photo ->
                val label = "Saving frame ${index + 1} of $total to Gallery…"
                onProgress(ExportProgress(completed = index, total = total, label = label))
                DownloadNotificationHelper.showProgress(
                    context = context,
                    notificationId = notifId,
                    title = "Downloading Event Roll",
                    content = label,
                    completed = index,
                    total = total
                )
                val bytes = resolveFullBytes(photo)
                    ?: photo.thumbBase64.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
                    ?: return@forEachIndexed
                val guestSlug = photo.guestName.replace(Regex("[^a-zA-Z0-9]+"), "_").take(16)
                val ext = if (isWebPBytes(bytes)) "webp" else "jpg"
                val fileName = "SnapRoll_${eventCode}_${String.format("%03d", index + 1)}_${guestSlug}.$ext"
                val saved = saveJpegToGallery(context, bytes, fileName, eventCode, showNotification = false)
                if (saved.isSuccess) savedCount++
            }
            onProgress(ExportProgress(total, total, "Saved $savedCount photos to Gallery"))
            DownloadNotificationHelper.showCompleted(
                context = context,
                notificationId = notifId,
                title = "Download Complete",
                content = "Saved $savedCount photos to Pictures/SnapRoll/$eventCode"
            )
            Result.success(savedCount)
        } catch (e: Exception) {
            DownloadNotificationHelper.showError(
                context = context,
                notificationId = notifId,
                title = "Download Failed",
                content = e.localizedMessage ?: "Gallery download failed"
            )
            Result.failure(e)
        }
    }

    suspend fun saveSelectedPhotosToGallery(
        context: Context,
        eventCode: String,
        items: List<GalleryPhotoItem>,
        resolveFullBytes: suspend (GalleryPhotoItem) -> ByteArray?,
        onProgress: (ExportProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val notifId = DownloadNotificationHelper.allocateId()
        val total = items.size
        if (total == 0) {
            return@withContext Result.failure(IllegalStateException("Select at least one photo first"))
        }
        DownloadNotificationHelper.showProgress(
            context = context,
            notificationId = notifId,
            title = "Downloading Selected Photos",
            content = "Saving 1 of $total…",
            completed = 0,
            total = total
        )
        try {
            var savedCount = 0
            items.forEachIndexed { index, item ->
                val label = "Downloading ${index + 1} / $total…"
                onProgress(ExportProgress(completed = index, total = total, label = label))
                DownloadNotificationHelper.showProgress(
                    context = context,
                    notificationId = notifId,
                    title = "Downloading Selected Photos",
                    content = label,
                    completed = index,
                    total = total
                )
                val bytes = resolveFullBytes(item)
                    ?: item.thumbBase64.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
                    ?: return@forEachIndexed
                val guestSlug = item.guestName.replace(Regex("[^a-zA-Z0-9]+"), "_").take(16)
                val ext = if (isWebPBytes(bytes)) "webp" else "jpg"
                val fileName = "SnapRoll_${eventCode}_shot${item.shotNumber}_${guestSlug}_${item.photoId.takeLast(5)}.$ext"
                val saved = saveJpegToGallery(context, bytes, fileName, eventCode, showNotification = false)
                if (saved.isSuccess) savedCount++
            }
            onProgress(ExportProgress(total, total, "Saved $savedCount photos"))
            DownloadNotificationHelper.showCompleted(
                context = context,
                notificationId = notifId,
                title = "Photos Downloaded",
                content = "Saved $savedCount selected photos to Pictures/SnapRoll/$eventCode"
            )
            Result.success(savedCount)
        } catch (e: Exception) {
            DownloadNotificationHelper.showError(
                context = context,
                notificationId = notifId,
                title = "Download Failed",
                content = e.localizedMessage ?: "Could not save selected photos"
            )
            Result.failure(e)
        }
    }

    suspend fun exportSelectedPhotosToZip(
        context: Context,
        destinationUri: Uri,
        items: List<GalleryPhotoItem>,
        resolveFullBytes: suspend (GalleryPhotoItem) -> ByteArray?,
        onProgress: (ExportProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val notifId = DownloadNotificationHelper.allocateId()
        val total = items.size
        if (total == 0) {
            return@withContext Result.failure(IllegalStateException("Select at least one photo first"))
        }
        DownloadNotificationHelper.showProgress(
            context = context,
            notificationId = notifId,
            title = "Exporting Selected ZIP",
            content = "Packing 1 of $total…",
            completed = 0,
            total = total
        )
        try {
            var exportedCount = 0
            context.contentResolver.openOutputStream(destinationUri)?.use { rawOut ->
                ZipOutputStream(rawOut).use { zip ->
                    items.forEachIndexed { index, item ->
                        val label = "Packing ${index + 1} / $total…"
                        onProgress(ExportProgress(completed = index, total = total, label = label))
                        DownloadNotificationHelper.showProgress(
                            context = context,
                            notificationId = notifId,
                            title = "Exporting Selected ZIP",
                            content = label,
                            completed = index,
                            total = total
                        )
                        val bytes = resolveFullBytes(item)
                            ?: item.thumbBase64.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
                            ?: return@forEachIndexed
                        val guestSlug = item.guestName.replace(Regex("[^a-zA-Z0-9]+"), "_").take(16)
                        val ext = if (isWebPBytes(bytes)) "webp" else "jpg"
                        val entryName = "${item.eventCode}_${String.format("%03d", index + 1)}_${guestSlug}_shot${item.shotNumber}.$ext"
                        zip.putNextEntry(ZipEntry(entryName))
                        zip.write(bytes)
                        zip.closeEntry()
                        exportedCount++
                    }
                    zip.finish()
                }
            } ?: throw IllegalStateException("Unable to open ZIP destination")

            onProgress(ExportProgress(total, total, "ZIP export complete"))
            DownloadNotificationHelper.showCompleted(
                context = context,
                notificationId = notifId,
                title = "Selected ZIP Ready",
                content = "Exported $exportedCount selected photos"
            )
            Result.success(exportedCount)
        } catch (e: Exception) {
            DownloadNotificationHelper.showError(
                context = context,
                notificationId = notifId,
                title = "ZIP Export Failed",
                content = e.localizedMessage ?: "Export interrupted"
            )
            Result.failure(e)
        }
    }
}
