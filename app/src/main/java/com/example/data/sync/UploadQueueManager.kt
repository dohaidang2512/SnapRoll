package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.example.data.local.PendingShotDao
import com.example.data.local.PendingShotEntity
import com.example.data.local.ShotUploadStatus
import com.example.data.remote.SnapRollRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min
import kotlin.math.pow

class UploadQueueManager(
    private val context: Context,
    private val dao: PendingShotDao,
    private val repository: SnapRollRepository,
    private val userId: String,
    private val scope: CoroutineScope,
    private val onEventDeletedDetected: (String) -> Unit = {}
) {
    private val syncMutex = Mutex()
    private var loopJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val deletedEventCodes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    fun start() {
        registerConnectivityMonitor()
        loopJob?.cancel()
        loopJob = scope.launch(Dispatchers.IO) {
            runCatching { dao.resetStuckUploading(userId) }
            while (isActive) {
                if (_isOnline.value) {
                    processDueUploads()
                }
                delay(4_000L)
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        unregisterConnectivityMonitor()
    }

    fun triggerImmediateSync() {
        scope.launch(Dispatchers.IO) {
            runCatching { dao.resetFailedForRetry(userId) }
            processDueUploads()
        }
    }

    fun markEventActive(eventCode: String) {
        val normalized = SnapRollRepository.normalizeEventCode(eventCode)
        if (normalized.isNotBlank()) {
            deletedEventCodes.remove(normalized)
        }
    }

    suspend fun cancelAndDeleteEventShots(eventCode: String) {
        val normalized = SnapRollRepository.normalizeEventCode(eventCode)
        if (normalized.isBlank()) return
        deletedEventCodes.add(normalized)
        withContext(Dispatchers.IO) {
            val localShots = runCatching { dao.getEventShotsOnce(normalized, userId) }.getOrDefault(emptyList())
            localShots.forEach { shot ->
                runCatching { File(shot.thumbLocalPath).delete() }
                runCatching { File(shot.fullLocalPath).delete() }
            }
            runCatching { dao.deleteByEventCode(normalized, userId) }
        }
    }

    fun discardShot(photoId: String) {
        scope.launch(Dispatchers.IO) {
            val shot = dao.getByPhotoId(photoId)
            if (shot != null) {
                runCatching { File(shot.thumbLocalPath).delete() }
                runCatching { File(shot.fullLocalPath).delete() }
            }
            dao.deleteByPhotoId(photoId)
        }
    }

    suspend fun enqueueAndSync(entity: PendingShotEntity) {
        deletedEventCodes.remove(SnapRollRepository.normalizeEventCode(entity.eventCode))
        withContext(Dispatchers.IO) {
            dao.upsert(entity)
        }
        scope.launch(Dispatchers.IO) {
            processDueUploads()
        }
    }

    @Volatile
    private var queueDirty = false

    private suspend fun processDueUploads() {
        if (!syncMutex.tryLock()) {
            queueDirty = true
            return
        }
        try {
            do {
                queueDirty = false
                val due = dao.getDueUploads(userId, System.currentTimeMillis())
                if (due.isEmpty()) break
                _isSyncing.value = true
                for (shot in due) {
                    if (!_isOnline.value) break
                    val normCode = SnapRollRepository.normalizeEventCode(shot.eventCode)
                    if (normCode in deletedEventCodes) {
                        runCatching { File(shot.thumbLocalPath).delete() }
                        runCatching { File(shot.fullLocalPath).delete() }
                        runCatching { dao.deleteByPhotoId(shot.photoId) }
                        continue
                    }
                    uploadSingleShot(shot)
                }
            } while (queueDirty && _isOnline.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Queue processing cycle error: ${e.message}")
        } finally {
            _isSyncing.value = false
            syncMutex.unlock()
        }
    }

    private suspend fun uploadSingleShot(shot: PendingShotEntity) {
        val normCode = SnapRollRepository.normalizeEventCode(shot.eventCode)
        if (normCode in deletedEventCodes) {
            runCatching { File(shot.thumbLocalPath).delete() }
            runCatching { File(shot.fullLocalPath).delete() }
            runCatching { dao.deleteByPhotoId(shot.photoId) }
            return
        }

        dao.updateUploadState(
            photoId = shot.photoId,
            status = ShotUploadStatus.UPLOADING,
            retryCount = shot.retryCount,
            nextRetryAtMs = shot.nextRetryAtMs,
            lastError = null
        )

        val thumbFile = File(shot.thumbLocalPath)
        val fullFile = File(shot.fullLocalPath)
        if (!thumbFile.exists() || !fullFile.exists()) {
            dao.updateUploadState(
                photoId = shot.photoId,
                status = ShotUploadStatus.FAILED,
                retryCount = shot.retryCount + 1,
                nextRetryAtMs = Long.MAX_VALUE,
                lastError = "Local film frame file missing"
            )
            return
        }

        val thumbBytes = thumbFile.readBytes()
        val fullBytes = fullFile.readBytes()
        val mimeType = if (shot.fullLocalPath.endsWith(".webp", ignoreCase = true)) {
            "image/webp"
        } else {
            "image/jpeg"
        }

        val result = repository.uploadProcessedShot(
            photoId = shot.photoId,
            eventCode = shot.eventCode,
            hostUid = shot.hostUid,
            guestName = shot.guestName,
            preset = shot.preset,
            dateStampText = shot.dateStampText,
            shotNumber = shot.shotNumber,
            aspectRatio = shot.aspectRatio.toDouble(),
            thumbBytes = thumbBytes,
            fullBytes = fullBytes,
            mimeType = mimeType,
            width = shot.width,
            height = shot.height
        )

        if (normCode in deletedEventCodes) {
            runCatching { thumbFile.delete() }
            runCatching { fullFile.delete() }
            runCatching { dao.deleteByPhotoId(shot.photoId) }
            return
        }

        if (result.isSuccess) {
            dao.updateUploadState(
                photoId = shot.photoId,
                status = ShotUploadStatus.UPLOADED,
                retryCount = shot.retryCount,
                nextRetryAtMs = 0L,
                lastError = null
            )
        } else {
            val rawErr = result.exceptionOrNull()?.localizedMessage?.trim().orEmpty()
            val isTerminalDeleted = rawErr.contains("EVENT_DELETED", ignoreCase = true)
            if (isTerminalDeleted) {
                cancelAndDeleteEventShots(normCode)
                onEventDeletedDetected(normCode)
                return
            }

            val friendlyErr = when {
                rawErr.contains("PERMISSION_DENIED", ignoreCase = true) ->
                    "Upload permission denied — tap Retry to refresh access"
                rawErr.contains("UNAVAILABLE", ignoreCase = true) ||
                    rawErr.contains("DEADLINE_EXCEEDED", ignoreCase = true) ||
                    rawErr.contains("timed out", ignoreCase = true) ->
                    "Network unstable — auto-retrying soon"
                rawErr.isBlank() -> "Upload interrupted — scheduled for retry"
                else -> rawErr.take(140)
            }
            val nextRetryCount = shot.retryCount + 1
            // Exponential backoff: 2s, 4s, 8s, 16s, 32s (capped at 60s)
            val backoffMs = min(60_000L, (2_000.0 * 2.0.pow((nextRetryCount - 1).coerceAtMost(5))).toLong())
            dao.updateUploadState(
                photoId = shot.photoId,
                status = ShotUploadStatus.FAILED,
                retryCount = nextRetryCount,
                nextRetryAtMs = System.currentTimeMillis() + backoffMs,
                lastError = friendlyErr
            )
        }
    }

    private fun checkCurrentConnectivity(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return true
            val caps = cm.getNetworkCapabilities(network) ?: return true
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerConnectivityMonitor() {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isOnline.value = true
                    scope.launch(Dispatchers.IO) { processDueUploads() }
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkCurrentConnectivity()
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (e: Exception) {
            Log.w(TAG, "Connectivity monitor registration skipped: ${e.message}")
        }
    }

    private fun unregisterConnectivityMonitor() {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            networkCallback?.let { cm.unregisterNetworkCallback(it) }
            networkCallback = null
        } catch (_: Exception) {
            // Safe cleanup
        }
    }

    private companion object {
        const val TAG = "UploadQueueManager"
    }
}
