package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DriveFolderResult(
    val folderId: String,
    val webViewLink: String
)

data class DriveUploadedFile(
    val fileId: String,
    val name: String,
    val webViewLink: String
)

data class DriveImageItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val webViewLink: String,
    val thumbnailLink: String,
    val createdTime: String
)

/**
 * Pure-Android Google Drive REST API v3 client using OAuth 2.0 Bearer tokens
 * granted via the `https://www.googleapis.com/auth/drive.file` scope.
 *
 * Supports:
 * - Permanent SnapRoll cloud backup folders (`SnapRoll / <EventTitle> (<EventCode>)`)
 * - Multipart full-resolution JPEG uploads
 * - Listing app-accessible Drive photos so users can upload them straight to the SnapRoll web gallery
 * - Downloading full-res Drive images for importing into an event roll
 */
object GoogleDriveService {
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    private const val TAG = "GoogleDriveService"
    private const val DRIVE_API = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_API = "https://www.googleapis.com/upload/drive/v3"

    suspend fun ensureEventFolder(
        accessToken: String,
        eventTitle: String,
        eventCode: String
    ): Result<DriveFolderResult> = withContext(Dispatchers.IO) {
        try {
            val rootFolder = findOrCreateFolder(accessToken, "SnapRoll", parentId = null)
            val safeTitle = eventTitle.trim().replace(Regex("[\"'\\\\/]"), " ").take(48).ifBlank { "Event Roll" }
            val folderName = "$safeTitle ($eventCode)"
            val eventFolder = findOrCreateFolder(accessToken, folderName, parentId = rootFolder.folderId)
            Result.success(eventFolder)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ensureEventFolder failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun uploadPhoto(
        accessToken: String,
        jpegBytes: ByteArray,
        fileName: String,
        folderId: String
    ): Result<DriveUploadedFile> = withContext(Dispatchers.IO) {
        try {
            // Check if file already exists in folder to avoid duplicates on re-backup
            val existing = findFileInFolder(accessToken, fileName, folderId)
            if (existing != null) {
                return@withContext Result.success(existing)
            }

            val boundary = "snaproll_${UUID.randomUUID().toString().replace("-", "")}"
            val metadataJson = JSONObject().apply {
                put("name", fileName)
                put("parents", JSONArray().put(folderId))
                put("mimeType", "image/jpeg")
            }.toString()

            val body = ByteArrayOutputStream().apply {
                write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray(Charsets.UTF_8))
                write(metadataJson.toByteArray(Charsets.UTF_8))
                write("\r\n--$boundary\r\n".toByteArray(Charsets.UTF_8))
                write("Content-Type: image/jpeg\r\n\r\n".toByteArray(Charsets.UTF_8))
                write(jpegBytes)
                write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }.toByteArray()

            val url = URL("$DRIVE_UPLOAD_API/files?uploadType=multipart&fields=id,name,webViewLink")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                setRequestProperty("Content-Length", body.size.toString())
            }
            try {
                conn.outputStream.use { it.write(body) }
                val code = conn.responseCode
                val responseText = readBody(if (code in 200..299) conn.inputStream else conn.errorStream)
                if (code !in 200..299) {
                    throw DriveApiException(code, parseGoogleError(responseText, code))
                }
                val json = JSONObject(responseText)
                val fileId = json.getString("id")
                val link = json.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$fileId/view" }
                Result.success(
                    DriveUploadedFile(
                        fileId = fileId,
                        name = json.optString("name", fileName),
                        webViewLink = link
                    )
                )
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "uploadPhoto failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun listDriveImages(
        accessToken: String,
        limit: Int = 40
    ): Result<List<DriveImageItem>> = withContext(Dispatchers.IO) {
        try {
            val query = URLEncoder.encode(
                "mimeType contains 'image/' and trashed = false",
                "UTF-8"
            )
            val fields = URLEncoder.encode(
                "files(id,name,mimeType,webViewLink,thumbnailLink,createdTime)",
                "UTF-8"
            )
            val orderBy = URLEncoder.encode("createdTime desc", "UTF-8")
            val json = executeJsonRequest(
                method = "GET",
                urlStr = "$DRIVE_API/files?q=$query&fields=$fields&orderBy=$orderBy&pageSize=${limit.coerceIn(1, 100)}",
                accessToken = accessToken
            )
            val arr = json.optJSONArray("files") ?: JSONArray()
            val out = mutableListOf<DriveImageItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isBlank()) continue
                out.add(
                    DriveImageItem(
                        id = id,
                        name = obj.optString("name", "SnapRoll Photo"),
                        mimeType = obj.optString("mimeType", "image/jpeg"),
                        webViewLink = obj.optString("webViewLink", "https://drive.google.com/file/d/$id/view"),
                        thumbnailLink = obj.optString("thumbnailLink", ""),
                        createdTime = obj.optString("createdTime", "")
                    )
                )
            }
            Result.success(out)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "listDriveImages failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun downloadDriveImage(
        accessToken: String,
        fileId: String
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val safeId = URLEncoder.encode(fileId, "UTF-8")
            val url = URL("$DRIVE_API/files/$safeId?alt=media")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 25_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errText = readBody(conn.errorStream)
                    throw DriveApiException(code, parseGoogleError(errText, code))
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) {
                    throw IllegalStateException("Downloaded Drive photo is empty")
                }
                Result.success(bytes)
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "downloadDriveImage failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun findOrCreateFolder(
        accessToken: String,
        folderName: String,
        parentId: String?
    ): DriveFolderResult {
        val escapedName = folderName.replace("'", "\\'")
        val parentClause = if (!parentId.isNullOrBlank()) " and '$parentId' in parents" else ""
        val q = URLEncoder.encode(
            "mimeType = 'application/vnd.google-apps.folder' and name = '$escapedName' and trashed = false$parentClause",
            "UTF-8"
        )
        val fields = URLEncoder.encode("files(id,name,webViewLink)", "UTF-8")
        val searchJson = executeJsonRequest(
            method = "GET",
            urlStr = "$DRIVE_API/files?q=$q&fields=$fields&pageSize=1",
            accessToken = accessToken
        )
        val files = searchJson.optJSONArray("files")
        if (files != null && files.length() > 0) {
            val first = files.getJSONObject(0)
            val id = first.getString("id")
            val link = first.optString("webViewLink").ifBlank { "https://drive.google.com/drive/folders/$id" }
            return DriveFolderResult(folderId = id, webViewLink = link)
        }

        val createBody = JSONObject().apply {
            put("name", folderName)
            put("mimeType", "application/vnd.google-apps.folder")
            if (!parentId.isNullOrBlank()) {
                put("parents", JSONArray().put(parentId))
            }
        }.toString()

        val created = executeJsonRequest(
            method = "POST",
            urlStr = "$DRIVE_API/files?fields=id,name,webViewLink",
            accessToken = accessToken,
            jsonBody = createBody
        )
        val id = created.getString("id")
        val link = created.optString("webViewLink").ifBlank { "https://drive.google.com/drive/folders/$id" }
        return DriveFolderResult(folderId = id, webViewLink = link)
    }

    private fun findFileInFolder(
        accessToken: String,
        fileName: String,
        folderId: String
    ): DriveUploadedFile? {
        val escapedName = fileName.replace("'", "\\'")
        val q = URLEncoder.encode(
            "name = '$escapedName' and '$folderId' in parents and trashed = false",
            "UTF-8"
        )
        val fields = URLEncoder.encode("files(id,name,webViewLink)", "UTF-8")
        val searchJson = executeJsonRequest(
            method = "GET",
            urlStr = "$DRIVE_API/files?q=$q&fields=$fields&pageSize=1",
            accessToken = accessToken
        )
        val files = searchJson.optJSONArray("files") ?: return null
        if (files.length() == 0) return null
        val obj = files.getJSONObject(0)
        val id = obj.optString("id")
        if (id.isBlank()) return null
        return DriveUploadedFile(
            fileId = id,
            name = obj.optString("name", fileName),
            webViewLink = obj.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" }
        )
    }

    private fun executeJsonRequest(
        method: String,
        urlStr: String,
        accessToken: String,
        jsonBody: String? = null
    ): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val text = readBody(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                throw DriveApiException(code, parseGoogleError(text, code))
            }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBody(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun parseGoogleError(raw: String, code: Int): String {
        return try {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "Google Drive error ($code)"
        } catch (_: Exception) {
            if (code == 401) "Google Drive authorization expired — tap Connect Google Drive"
            else "Google Drive error ($code)"
        }
    }
}

class DriveApiException(
    val statusCode: Int,
    override val message: String
) : Exception(message)
