package com.example.web

import android.content.Context
import android.util.Log
import com.example.data.model.EventDoc
import com.example.data.model.EventPhotoDoc
import com.example.data.remote.SnapRollRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight embedded Venue Wi-Fi HTTP server so guests who scan the Event QR code
 * immediately open the SnapRoll Disposable Camera website in their mobile browser
 * with zero app download required, bridging uploads & gallery reads to Firestore.
 */
class GuestWebServer(
    private val appContext: Context,
    private val repository: SnapRollRepository,
    private val activeEventProvider: () -> EventDoc?,
    private val accentHexProvider: () -> String,
    private val onWebPhotoUploaded: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionSemaphore = Semaphore(64)
    private val rateBuckets = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var cachedGalleryCode: String = ""
    @Volatile
    private var cachedGalleryAtMs: Long = 0L
    @Volatile
    private var cachedGalleryDocs: List<EventPhotoDoc> = emptyList()

    private val _baseUrl = MutableStateFlow<String?>(null)
    val baseUrl: StateFlow<String?> = _baseUrl.asStateFlow()

    private val cachedHtmlBytes: ByteArray by lazy {
        runCatching {
            appContext.assets.open("guest_web.html").use { it.readBytes() }
        }.getOrElse {
            "<html><body><h2>SnapRoll Web</h2></body></html>".toByteArray(Charsets.UTF_8)
        }
    }

    fun start(preferredPort: Int = 8765) {
        if (acceptJob?.isActive == true && serverSocket?.isClosed == false) {
            refreshAdvertisedUrl()
            return
        }
        acceptJob = scope.launch {
            val socket = openAvailableSocket(preferredPort) ?: run {
                Log.w(TAG, "Unable to bind embedded GuestWebServer port")
                return@launch
            }
            serverSocket = socket
            val port = socket.localPort
            val hostIp = resolveLanIpv4Address() ?: "127.0.0.1"
            _baseUrl.value = "http://$hostIp:$port"
            Log.i(TAG, "GuestWebServer listening on http://$hostIp:$port")

            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                launch {
                    connectionSemaphore.withPermit {
                        handleClient(client)
                    }
                }
            }
        }
    }

    fun refreshAdvertisedUrl() {
        val port = serverSocket?.localPort ?: return
        val hostIp = resolveLanIpv4Address() ?: "127.0.0.1"
        _baseUrl.value = "http://$hostIp:$port"
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _baseUrl.value = null
    }

    private fun openAvailableSocket(startPort: Int): ServerSocket? {
        for (port in startPort..(startPort + 10)) {
            try {
                return ServerSocket(port, 256).apply {
                    reuseAddress = true
                }
            } catch (_: Exception) {
                // try next port
            }
        }
        return null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 15_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val clientIp = client.inetAddress?.hostAddress ?: "unknown"
            var contentLength = 0
            var headerCount = 0
            while (headerCount < MAX_HEADERS) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                headerCount++
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    if (key == "content-length") {
                        val parsed = value.toLongOrNull() ?: 0L
                        if (parsed > MAX_BODY_BYTES) {
                            writeJson(output, 413, JSONObject().put("error", "Payload too large"))
                            return
                        }
                        contentLength = parsed.coerceIn(0L, MAX_BODY_BYTES.toLong()).toInt()
                    }
                }
            }

            val bodyBytes = if (contentLength > 0) {
                readExactBytes(input, contentLength)
            } else ByteArray(0)

            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val query = if (qIdx >= 0) parseQuery(rawTarget.substring(qIdx + 1)) else emptyMap()

            if (method == "OPTIONS") {
                writeResponse(output, 204, "No Content", "text/plain", ByteArray(0))
                return
            }

            try {
                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        writeResponse(output, 200, "OK", "text/html; charset=utf-8", cachedHtmlBytes)
                    }

                    method == "GET" && path.startsWith("/_vercel/") -> {
                        writeResponse(output, 200, "OK", "application/javascript; charset=utf-8", ByteArray(0))
                    }

                    method == "GET" && path == "/api/event" -> {
                        val event = activeEventProvider()
                        if (event == null) {
                            writeJson(output, 404, JSONObject().put("error", "No active event"))
                        } else {
                            val json = JSONObject()
                                .put("eventCode", event.eventCode)
                                .put("title", event.title)
                                .put("maxShotsPerGuest", event.maxShotsPerGuest)
                                .put("revealMode", event.revealMode)
                                .put("revealAtEpochMs", event.revealAtEpochMs)
                                .put("totalPhotosCount", event.totalPhotosCount)
                                .put("coverBase64", event.coverBase64)
                                .put("accentColor", accentHexProvider())
                            writeJson(output, 200, json)
                        }
                    }

                    method == "GET" && path == "/api/gallery" -> {
                        val event = activeEventProvider()
                        if (event == null) {
                            writeJson(output, 404, JSONObject().put("error", "No active event"))
                        } else if (event.isCurrentlyDeveloping()) {
                            writeJson(
                                output,
                                200,
                                JSONObject()
                                    .put("developing", true)
                                    .put("revealAtEpochMs", event.revealAtEpochMs)
                                    .put("photos", JSONArray())
                            )
                        } else {
                            val filter = query["filter"] ?: "all"
                            val guestName = query["guestName"].orEmpty().trim()
                            val nowMs = System.currentTimeMillis()
                            val docs = if (cachedGalleryCode == event.eventCode && (nowMs - cachedGalleryAtMs) < 2500L) {
                                cachedGalleryDocs
                            } else {
                                val res = repository.fetchGalleryPage(
                                    eventCode = event.eventCode,
                                    onlyMyRoll = false,
                                    hostModerationAll = false,
                                    pageSize = 60L,
                                    cursor = null
                                )
                                val fresh = res.getOrNull()?.photos.orEmpty()
                                cachedGalleryCode = event.eventCode
                                cachedGalleryAtMs = nowMs
                                cachedGalleryDocs = fresh
                                fresh
                            }
                            val arr = JSONArray()
                            docs
                                .filter { doc ->
                                    filter != "mine" || guestName.isBlank() || doc.guestName.equals(guestName, ignoreCase = true)
                                }
                                .forEach { doc ->
                                    arr.put(
                                        JSONObject()
                                            .put("id", doc.id)
                                            .put("guestName", doc.guestName)
                                            .put("preset", doc.preset)
                                            .put("dateStampText", doc.dateStampText)
                                            .put("shotNumber", doc.shotNumber)
                                            .put("aspectRatio", doc.aspectRatio)
                                            .put("thumbUrl", doc.thumbUrl)
                                            .put("fullUrl", doc.fullUrl)
                                            .put("mimeType", doc.mimeType)
                                            .put("thumbBase64", doc.thumbBase64)
                                            .put("likeCount", doc.likeCount)
                                            .put("createdAtMs", doc.createdAt?.toDate()?.time ?: 0L)
                                    )
                                }
                            writeJson(output, 200, JSONObject().put("photos", arr))
                        }
                    }

                    method == "GET" && path == "/api/photo" -> {
                        val event = activeEventProvider()
                        val photoId = query["id"].orEmpty().trim()
                        if (event == null || !VALID_ID_REGEX.matches(photoId)) {
                            writeJson(output, 400, JSONObject().put("error", "Invalid event or photo id"))
                        } else {
                            val knownFullUrl = cachedGalleryDocs
                                .firstOrNull { it.id == photoId }
                                ?.fullUrl
                                .orEmpty()
                            val res = repository.fetchFullResBytes(event.eventCode, photoId, knownFullUrl)
                            res.fold(
                                onSuccess = { bytes ->
                                    val isWebp = bytes.size >= 12 &&
                                        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                                        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                                        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
                                        bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
                                    val mime = if (isWebp) "image/webp" else "image/jpeg"
                                    val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                                    writeJson(
                                        output,
                                        200,
                                        JSONObject()
                                            .put("fullBase64", b64)
                                            .put("mimeType", mime)
                                    )
                                },
                                onFailure = {
                                    writeJson(output, 404, JSONObject().put("error", "Photo not found"))
                                }
                            )
                        }
                    }

                    method == "POST" && path == "/api/upload" -> {
                        if (!allowRate("upload:$clientIp", MAX_UPLOADS_PER_MIN)) {
                            writeJson(output, 429, JSONObject().put("error", "Too many uploads, please slow down"))
                            return
                        }
                        val event = activeEventProvider()
                        if (event == null) {
                            writeJson(output, 404, JSONObject().put("error", "No active event"))
                        } else {
                            val json = JSONObject(String(bodyBytes, Charsets.UTF_8))
                            val thumbB64 = json.optString("thumbBase64", "")
                            val fullB64 = json.optString("fullBase64", "")
                            if (thumbB64.length !in 10..700_000 || fullB64.length !in 10..800_000) {
                                writeJson(output, 400, JSONObject().put("error", "Invalid image payload size"))
                                return
                            }
                            val thumbBytes = runCatching {
                                android.util.Base64.decode(thumbB64.substringAfter("base64,"), android.util.Base64.DEFAULT)
                            }.getOrNull()
                            val fullBytes = runCatching {
                                android.util.Base64.decode(fullB64.substringAfter("base64,"), android.util.Base64.DEFAULT)
                            }.getOrNull()
                            if (thumbBytes == null || fullBytes == null || thumbBytes.isEmpty() || fullBytes.isEmpty() ||
                                thumbBytes.size > 512_000 || fullBytes.size > 512_000
                            ) {
                                writeJson(output, 400, JSONObject().put("error", "Compressed image must be under 500 KB"))
                                return
                            }
                            val rawMime = json.optString("mimeType", "image/jpeg").lowercase()
                            val safeMime = if (rawMime.contains("webp")) "image/webp" else "image/jpeg"
                            val photoId = SnapRollRepository.generateSortablePhotoId()
                            val rawPreset = json.optString("preset", "RUBY_NOIR")
                            val safePreset = if (rawPreset in VALID_PRESETS) rawPreset else "RUBY_NOIR"
                            val res = repository.uploadProcessedShot(
                                photoId = photoId,
                                eventCode = event.eventCode,
                                hostUid = event.hostUid,
                                guestName = json.optString("guestName", "Web Guest").trim().take(30).ifBlank { "Web Guest" },
                                preset = safePreset,
                                dateStampText = json.optString("dateStampText", "").take(16),
                                shotNumber = json.optInt("shotNumber", 1).coerceIn(1, 100),
                                aspectRatio = json.optDouble("aspectRatio", 0.75).coerceIn(0.4, 2.5),
                                thumbBytes = thumbBytes,
                                fullBytes = fullBytes,
                                mimeType = safeMime,
                                width = json.optInt("width", 960).coerceIn(64, 4096),
                                height = json.optInt("height", 1280).coerceIn(64, 4096),
                                skipGuestShotIncrement = true
                            )
                            res.fold(
                                onSuccess = {
                                    cachedGalleryAtMs = 0L
                                    onWebPhotoUploaded()
                                    writeJson(output, 200, JSONObject().put("ok", true).put("photoId", photoId))
                                },
                                onFailure = { err ->
                                    Log.w(TAG, "LAN upload failed", err)
                                    writeJson(output, 500, JSONObject().put("error", err.message ?: "Upload failed"))
                                }
                            )
                        }
                    }

                    method == "POST" && path == "/api/like" -> {
                        if (!allowRate("like:$clientIp", MAX_LIKES_PER_MIN)) {
                            writeJson(output, 429, JSONObject().put("error", "Too many requests"))
                            return
                        }
                        val event = activeEventProvider()
                        if (event == null) {
                            writeJson(output, 404, JSONObject().put("error", "No active event"))
                        } else {
                            val json = JSONObject(String(bodyBytes, Charsets.UTF_8))
                            val photoId = json.optString("photoId", "").trim()
                            val shouldLike = json.optBoolean("shouldLike", true)
                            if (!VALID_ID_REGEX.matches(photoId)) {
                                writeJson(output, 400, JSONObject().put("error", "Invalid photoId"))
                            } else {
                                val res = repository.toggleLike(event.eventCode, photoId, shouldLike)
                                if (res.isSuccess) cachedGalleryAtMs = 0L
                                writeJson(output, if (res.isSuccess) 200 else 500, JSONObject().put("ok", res.isSuccess))
                            }
                        }
                    }

                    else -> {
                        writeJson(output, 404, JSONObject().put("error", "Not found"))
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Request error on $path", e)
                writeJson(output, 500, JSONObject().put("error", "Request could not be completed"))
            }
        }
    }

    private fun allowRate(bucketKey: String, maxPerMinute: Int): Boolean {
        val now = System.currentTimeMillis()
        val windowStart = now - 60_000L
        val deque = rateBuckets.computeIfAbsent(bucketKey) { ArrayDeque() }
        synchronized(deque) {
            while (deque.isNotEmpty() && deque.first() < windowStart) {
                deque.removeFirst()
            }
            if (deque.size >= maxPerMinute) return false
            deque.addLast(now)
            return true
        }
    }

    private fun writeJson(output: OutputStream, status: Int, json: JSONObject) {
        val statusText = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            429 -> "Too Many Requests"
            else -> "Internal Server Error"
        }
        writeResponse(
            output,
            status,
            statusText,
            "application/json; charset=utf-8",
            json.toString().toByteArray(Charsets.UTF_8)
        )
    }

    private fun writeResponse(
        output: OutputStream,
        status: Int,
        statusText: String,
        contentType: String,
        body: ByteArray
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("X-Frame-Options: DENY\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        while (buf.size() < MAX_HEADER_LINE_BYTES) {
            val b = input.read()
            if (b == -1) {
                return if (buf.size() == 0) null else buf.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val bytes = buf.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            buf.write(b)
            prev = b
        }
        return buf.toString("UTF-8")
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(result, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == length) result else result.copyOf(offset)
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        raw.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    companion object {
        private const val TAG = "GuestWebServer"
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024
        private const val MAX_HEADER_LINE_BYTES = 8192
        private const val MAX_HEADERS = 64
        private const val MAX_UPLOADS_PER_MIN = 25
        private const val MAX_LIKES_PER_MIN = 40
        private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
        private val VALID_PRESETS = setOf("NO_FILTER", "WARM_GOLD", "CRISP_FUJI", "BW_RETRO", "RUBY_NOIR")

        fun resolveLanIpv4Address(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val preferred = interfaces
                    .filter { it.isUp && !it.isLoopback }
                    .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("ap") }
                for (iface in preferred) {
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            return addr.hostAddress
                        }
                    }
                }
                for (iface in preferred) {
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress
                        }
                    }
                }
                null
            } catch (_: Exception) {
                null
            }
        }
    }
}
