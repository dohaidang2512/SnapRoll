package com.example.data.remote

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.R
import com.example.data.model.EventDoc
import com.example.data.model.EventPhotoDoc
import com.example.data.model.GuestRollDoc
import com.example.data.model.JoinedEventRef
import com.example.data.model.PhotoPayloadDoc
import com.example.data.model.RevealMode
import com.example.data.model.UserEventLikeDoc
import com.example.data.model.UserPreferencesDoc
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

data class GalleryPageResult(
    val photos: List<EventPhotoDoc>,
    val lastSnapshot: DocumentSnapshot?,
    val hasMore: Boolean
)

data class EventSnapshotState(
    val event: EventDoc?,
    val isFromCache: Boolean
)

class SnapRollRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val storageProvider: () -> FirebaseStorage? = { runCatching { Firebase.storage }.getOrNull() }
) {
    private val storageOrNull: FirebaseStorage? by lazy { storageProvider() }

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeJoinedEvents(userId: String): Flow<List<JoinedEventRef>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/joinedEvents"
        emitAll(
            db.collection("users").document(uid).collection("joinedEvents")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        JoinedEventRef::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEvent(eventCode: String): Flow<EventSnapshotState> = flow {
        val uid = requireUserId()
        val code = normalizeEventCode(eventCode)
        val path = "events/$code"
        emitAll(
            db.collection("events").document(code)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val doc = if (snapshot.exists()) {
                        snapshot.toObject(
                            EventDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                    EventSnapshotState(
                        event = doc,
                        isFromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun checkEventExistsOnServer(eventCode: String): Boolean? {
        val code = normalizeEventCode(eventCode)
        if (code.isBlank()) return false
        return try {
            requireUserId()
            val snap = withTimeout(10_000L) {
                db.collection("events").document(code).get(Source.SERVER).await()
            }
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun removeStaleJoinedEvent(eventCode: String): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = "users/joinedEvents/$code"
        return try {
            val uid = requireUserId()
            withTimeout(10_000L) {
                db.collection("users").document(uid)
                    .collection("joinedEvents").document(code)
                    .delete()
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeGuestRoll(eventCode: String, guestUid: String): Flow<GuestRollDoc?> = flow {
        val uid = requireUserId()
        check(uid == guestUid) { "Signed-in user mismatch" }
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/guests/$uid"
        emitAll(
            db.collection("events").document(code)
                .collection("guests").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            GuestRollDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserLikes(userId: String): Flow<Set<String>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/eventLikes"
        emitAll(
            db.collection("users").document(uid).collection("eventLikes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserEventLikeDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.photoId }.toSet()
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserPreferences(userId: String): Flow<UserPreferencesDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/preferences/settings"
        emitAll(
            db.collection("users").document(uid)
                .collection("preferences").document("settings")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferencesDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveUserPreferences(userId: String, prefs: UserPreferencesDoc): Result<Unit> {
        val path = "users/$userId/preferences/settings"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val safeLang = if (prefs.language == "vi") "vi" else "en"
            val allowedThemePresets = setOf(
                "OBSIDIAN_RUBY", "MIDNIGHT_GOLD", "EMERALD_FUJI",
                "COBALT_NIGHT", "VELVET_PLUM", "MONOCHROME_NOIR"
            )
            val safeThemePreset = if (prefs.themePreset in allowedThemePresets) prefs.themePreset else "OBSIDIAN_RUBY"
            val allowedFilmPresets = setOf("NO_FILTER", "WARM_GOLD", "CRISP_FUJI", "BW_RETRO", "RUBY_NOIR")
            val safeFilmPreset = if (prefs.defaultPreset in allowedFilmPresets) prefs.defaultPreset else "RUBY_NOIR"
            val allowedFlashModes = setOf("OFF", "HARDWARE", "SCREEN_FLASH")
            val safeFlashMode = if (prefs.defaultFlashMode in allowedFlashModes) prefs.defaultFlashMode else "OFF"
            val safeLastCode = normalizeEventCode(prefs.lastEventCode).let {
                if (it.matches(Regex("^[A-Z0-9]{4,12}$"))) it else ""
            }
            val payload = mapOf(
                "language" to safeLang,
                "themePreset" to safeThemePreset,
                "customHue" to prefs.customHue.coerceIn(0.0, 360.0),
                "useCustomHue" to prefs.useCustomHue,
                "glowIntensity" to prefs.glowIntensity.coerceIn(0.05, 0.85),
                "imageVeilAlpha" to prefs.imageVeilAlpha.coerceIn(0.25, 0.92),
                "customBgBase64" to prefs.customBgBase64.take(155_000),
                "defaultPreset" to safeFilmPreset,
                "defaultFlashMode" to safeFlashMode,
                "dateStampEnabled" to prefs.dateStampEnabled,
                "shutterSoundEnabled" to prefs.shutterSoundEnabled,
                "defaultNickname" to prefs.defaultNickname.trim().take(30),
                "lastEventCode" to safeLastCode,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("preferences").document("settings")
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createEvent(
        title: String,
        hostNickname: String,
        maxShotsPerGuest: Int,
        revealMode: RevealMode,
        revealAtEpochMs: Long,
        hostPin: String,
        coverBase64: String = ""
    ): Result<EventDoc> {
        val cleanTitle = title.trim().take(60)
        val cleanHostName = hostNickname.trim().take(30).ifBlank { "Host" }
        val safeMaxShots = maxShotsPerGuest.coerceIn(1, 100)
        val pinHash = if (hostPin.isNotBlank()) sha256Hex(hostPin.trim()) else ""
        val safeCover = coverBase64.take(155_000)
        val safeRevealAtMs = if (revealMode == RevealMode.SCHEDULED) revealAtEpochMs.coerceAtLeast(0L) else 0L
        var code = generateEventCode()
        var path = "events/$code"

        return try {
            val uid = requireUserId()
            require(cleanTitle.isNotBlank()) { "Event title cannot be empty" }

            // Single atomic WriteBatch (events + host guest roll + joinedEvents pass) in 1 roundtrip
            var committed = false
            var lastError: Exception? = null
            for (attempt in 0 until 3) {
                path = "events/$code"
                val eventRef = db.collection("events").document(code)
                val guestRef = eventRef.collection("guests").document(uid)
                val joinedRef = db.collection("users").document(uid)
                    .collection("joinedEvents").document(code)

                val batch = db.batch()
                batch.set(
                    eventRef,
                    mapOf(
                        "eventCode" to code,
                        "title" to cleanTitle,
                        "hostUid" to uid,
                        "hostName" to cleanHostName,
                        "hostPinHash" to pinHash,
                        "maxShotsPerGuest" to safeMaxShots.toLong(),
                        "revealMode" to revealMode.name,
                        "revealAtEpochMs" to safeRevealAtMs,
                        "totalPhotosCount" to 0L,
                        "coverBase64" to safeCover,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    guestRef,
                    mapOf(
                        "guestUid" to uid,
                        "eventCode" to code,
                        "hostUid" to uid,
                        "nickname" to cleanHostName,
                        "shotsTaken" to 0L,
                        "maxShots" to safeMaxShots.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    joinedRef,
                    mapOf(
                        "eventCode" to code,
                        "title" to cleanTitle,
                        "nickname" to cleanHostName,
                        "role" to "HOST",
                        "coverBase64" to safeCover,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                try {
                    withTimeout(15_000L) {
                        batch.commit().await()
                    }
                    committed = true
                    break
                } catch (e: FirebaseFirestoreException) {
                    lastError = e
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && attempt < 2) {
                        code = generateEventCode()
                        continue
                    }
                    throw e
                }
            }
            if (!committed) {
                throw lastError ?: IllegalStateException("Failed to create event")
            }

            Result.success(
                EventDoc(
                    id = code,
                    eventCode = code,
                    title = cleanTitle,
                    hostUid = uid,
                    hostName = cleanHostName,
                    hostPinHash = pinHash,
                    maxShotsPerGuest = safeMaxShots.toLong(),
                    revealMode = revealMode.name,
                    revealAtEpochMs = safeRevealAtMs,
                    totalPhotosCount = 0L,
                    coverBase64 = safeCover
                )
            )
        } catch (e: TimeoutCancellationException) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(IllegalStateException("Request timed out — check your internet connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinEvent(eventCodeRaw: String, nicknameRaw: String): Result<EventDoc> {
        val code = normalizeEventCode(eventCodeRaw)
        val nickname = nicknameRaw.trim().take(30)
        val eventPath = "events/$code"
        return try {
            val uid = requireUserId()
            require(code.matches(Regex("^[A-Z0-9]{4,12}$"))) {
                "Enter a valid 4–12 character event code (letters & numbers)"
            }
            require(nickname.isNotBlank()) { "Please enter your display nickname" }

            val eventRef = db.collection("events").document(code)
            val guestRef = eventRef.collection("guests").document(uid)
            val joinedRef = db.collection("users").document(uid)
                .collection("joinedEvents").document(code)

            // Fetch event, guest roll, and joinedEvents pass simultaneously (1 roundtrip)
            val (eventSnap, guestSnap, joinedSnap) = withTimeout(15_000L) {
                coroutineScope {
                    val eventDeferred = async { eventRef.get().await() }
                    val guestDeferred = async { guestRef.get().await() }
                    val joinedDeferred = async { joinedRef.get().await() }
                    Triple(eventDeferred.await(), guestDeferred.await(), joinedDeferred.await())
                }
            }

            if (!eventSnap.exists()) {
                return Result.failure(IllegalArgumentException("No event found for code \"$code\""))
            }
            val eventDoc = eventSnap.toObject(
                EventDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Could not parse event details"))

            val safeTitle = eventDoc.title.trim().take(60).ifBlank { code }
            val safeCover = eventDoc.coverBase64.take(155_000)
            val role = if (eventDoc.hostUid == uid) "HOST" else "GUEST"

            // Commit guest roll + joinedEvents pass in 1 atomic WriteBatch (1 roundtrip)
            val batch = db.batch()
            if (!guestSnap.exists()) {
                batch.set(
                    guestRef,
                    mapOf(
                        "guestUid" to uid,
                        "eventCode" to code,
                        "hostUid" to eventDoc.hostUid,
                        "nickname" to nickname,
                        "shotsTaken" to 0L,
                        "maxShots" to eventDoc.maxShotsPerGuest.coerceIn(1L, 100L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    guestRef,
                    mapOf(
                        "nickname" to nickname,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (!joinedSnap.exists()) {
                batch.set(
                    joinedRef,
                    mapOf(
                        "eventCode" to code,
                        "title" to safeTitle,
                        "nickname" to nickname,
                        "role" to role,
                        "coverBase64" to safeCover,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    joinedRef,
                    mapOf(
                        "title" to safeTitle,
                        "nickname" to nickname,
                        "role" to role,
                        "coverBase64" to safeCover,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            withTimeout(15_000L) {
                batch.commit().await()
            }

            Result.success(eventDoc)
        } catch (e: TimeoutCancellationException) {
            handleFirestoreError(e, OperationType.WRITE, eventPath)
            Result.failure(IllegalStateException("Request timed out — check your internet connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, eventPath)
            Result.failure(e)
        }
    }

    suspend fun fetchGalleryPage(
        eventCode: String,
        onlyMyRoll: Boolean,
        hostModerationAll: Boolean,
        pageSize: Long = 20L,
        cursor: DocumentSnapshot? = null
    ): Result<GalleryPageResult> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photos"
        return try {
            val uid = requireUserId()
            val collection = db.collection("events").document(code).collection("photos")
            var query = when {
                hostModerationAll -> collection.whereEqualTo("hostUid", uid)
                onlyMyRoll -> collection.whereEqualTo("guestUid", uid)
                else -> collection.whereEqualTo("feedKey", "${code}_VISIBLE")
            }
            if (cursor != null) {
                query = query.startAfter(cursor)
            }
            val snap = query.limit(pageSize).get().await()
            val docs = snap.documents
            val photos = snap.toObjects(
                EventPhotoDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(
                GalleryPageResult(
                    photos = photos,
                    lastSnapshot = docs.lastOrNull(),
                    hasMore = docs.size.toLong() >= pageSize
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeGalleryPhotos(
        eventCode: String,
        onlyMyRoll: Boolean,
        limitCount: Long = 30L
    ): Flow<GalleryPageResult> = flow {
        val uid = requireUserId()
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photos"
        val collection = db.collection("events").document(code).collection("photos")
        val query = if (onlyMyRoll) {
            collection.whereEqualTo("guestUid", uid).limit(limitCount.coerceIn(10L, 200L))
        } else {
            collection.whereEqualTo("feedKey", "${code}_VISIBLE").limit(limitCount.coerceIn(10L, 200L))
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    val docs = snap.documents
                    val photos = snap.toObjects(
                        EventPhotoDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    GalleryPageResult(
                        photos = photos,
                        lastSnapshot = docs.lastOrNull(),
                        hasMore = docs.size.toLong() >= limitCount.coerceIn(10L, 200L)
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureGuestMembership(eventCode: String, nicknameRaw: String): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/guests"
        return try {
            val uid = requireUserId()
            val eventRef = db.collection("events").document(code)
            val guestRef = eventRef.collection("guests").document(uid)
            val guestSnap = guestRef.get().await()
            if (guestSnap.exists()) return Result.success(Unit)

            val eventSnap = eventRef.get().await()
            if (!eventSnap.exists()) return Result.failure(IllegalArgumentException("Event $code not found"))
            val hostUid = eventSnap.getString("hostUid").orEmpty()
            val maxShots = (eventSnap.getLong("maxShotsPerGuest") ?: 27L).coerceIn(1L, 100L)
            val nickname = nicknameRaw.trim().take(30).ifBlank { "Guest" }
            if (hostUid.isBlank()) return Result.failure(IllegalStateException("Invalid event host"))

            guestRef.set(
                mapOf(
                    "guestUid" to uid,
                    "eventCode" to code,
                    "hostUid" to hostUid,
                    "nickname" to nickname,
                    "shotsTaken" to 0L,
                    "maxShots" to maxShots,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun uploadProcessedShot(
        photoId: String,
        eventCode: String,
        hostUid: String,
        guestName: String,
        preset: String,
        dateStampText: String,
        shotNumber: Int,
        aspectRatio: Double,
        thumbBytes: ByteArray,
        fullBytes: ByteArray,
        mimeType: String,
        width: Int,
        height: Int,
        skipGuestShotIncrement: Boolean = false
    ): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val photoPath = "events/$code/photos/$photoId"
        return try {
            val uid = requireUserId()
            val safeMime = if (mimeType == "image/webp") "image/webp" else "image/jpeg"
            require(thumbBytes.isNotEmpty() && fullBytes.isNotEmpty()) {
                "Compressed image bytes are empty"
            }
            require(fullBytes.size <= 512_000) {
                "Compressed photo exceeds 500 KB limit (${fullBytes.size / 1024} KB)"
            }
            require(thumbBytes.size <= 118_000) {
                "Compressed thumbnail exceeds 115 KB limit (${thumbBytes.size / 1024} KB)"
            }

            val (thumbBase64, fullBase64) = withContext(Dispatchers.Default) {
                Base64.encodeToString(thumbBytes, Base64.NO_WRAP) to
                    Base64.encodeToString(fullBytes, Base64.NO_WRAP)
            }
            require(thumbBase64.length in 10..160_000) {
                "Compressed thumbnail payload out of Firestore bounds (${thumbBase64.length} chars)"
            }
            require(fullBase64.length in 10..850_000) {
                "Compressed full-res payload out of Firestore bounds (${fullBase64.length} chars)"
            }

            withTimeout(45_000L) {
                val eventRef = db.collection("events").document(code)
                val photoRef = eventRef.collection("photos").document(photoId)
                val payloadRef = eventRef.collection("photoPayloads").document(photoId)
                val userPhotoRef = db.collection("users").document(uid).collection("photos").document(photoId)
                val guestRef = eventRef.collection("guests").document(uid)

                // STEP 1: Verify event still exists AND ensure guest membership before probing/writing photos.
                val (initialEventSnap, initialGuestSnap) = coroutineScope {
                    val eventDeferred = async {
                        runCatching { eventRef.get(Source.SERVER).await() }.getOrElse { eventRef.get().await() }
                    }
                    val guestDeferred = async { guestRef.get().await() }
                    eventDeferred.await() to guestDeferred.await()
                }
                if (!initialEventSnap.exists()) {
                    throw IllegalStateException("EVENT_DELETED: Event roll $code no longer exists")
                }

                val authoritativeHostUid = initialEventSnap.getString("hostUid")?.takeIf { it.isNotBlank() } ?: hostUid
                val authoritativeMaxShots = (initialEventSnap.getLong("maxShotsPerGuest") ?: 27L).coerceIn(1L, 100L)

                var guestSnap = initialGuestSnap
                if (!guestSnap.exists()) {
                    guestRef.set(
                        mapOf(
                            "guestUid" to uid,
                            "eventCode" to code,
                            "hostUid" to authoritativeHostUid,
                            "nickname" to guestName.take(30).ifBlank { "Guest" },
                            "shotsTaken" to 0L,
                            "maxShots" to authoritativeMaxShots,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    guestSnap = guestRef.get().await()
                }

                val resolvedHostUid = authoritativeHostUid.ifBlank { guestSnap.getString("hostUid").orEmpty() }
                val currentShotsTaken = guestSnap.getLong("shotsTaken") ?: 0L
                val maxShots = authoritativeMaxShots

                // STEP 2: Idempotency check in case a previous retry committed before network dropped
                val existingPhoto = runCatching { photoRef.get().await() }.getOrNull()
                if (existingPhoto != null && existingPhoto.exists()) {
                    return@withTimeout
                }

                // STEP 3: Commit zero-cost two-tier compressed Base64 payloads directly to Firestore
                val payloadPath = "events/$code/photoPayloads/$photoId"
                val safeGuestName = guestName.take(30).ifBlank { "Guest" }
                val safePreset = if (preset in setOf("NO_FILTER", "WARM_GOLD", "CRISP_FUJI", "BW_RETRO", "RUBY_NOIR")) {
                    preset
                } else {
                    "RUBY_NOIR"
                }
                val safeWidth = width.coerceIn(64, 4096).toLong()
                val safeHeight = height.coerceIn(64, 4096).toLong()
                val safeByteSize = fullBytes.size.toLong()
                val safeShotNum = shotNumber.coerceIn(1, 100).toLong()

                val photoData = mapOf(
                    "eventCode" to code,
                    "feedKey" to "${code}_VISIBLE",
                    "guestUid" to uid,
                    "hostUid" to resolvedHostUid,
                    "guestName" to safeGuestName,
                    "preset" to safePreset,
                    "dateStampText" to dateStampText.take(16),
                    "shotNumber" to safeShotNum,
                    "aspectRatio" to aspectRatio.coerceIn(0.4, 2.5),
                    "thumbBase64" to thumbBase64,
                    "mimeType" to safeMime,
                    "width" to safeWidth,
                    "height" to safeHeight,
                    "byteSize" to safeByteSize,
                    "likeCount" to 0L,
                    "hiddenByHost" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val payloadData = mapOf(
                    "eventCode" to code,
                    "guestUid" to uid,
                    "hostUid" to resolvedHostUid,
                    "fullBase64" to fullBase64,
                    "mimeType" to safeMime,
                    "byteSize" to safeByteSize,
                    "width" to safeWidth,
                    "height" to safeHeight,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val userPhotoData = mapOf(
                    "photoId" to photoId,
                    "eventCode" to code,
                    "guestUid" to uid,
                    "hostUid" to resolvedHostUid,
                    "preset" to safePreset,
                    "shotNumber" to safeShotNum,
                    "thumbBase64" to thumbBase64,
                    "payloadPath" to payloadPath,
                    "mimeType" to safeMime,
                    "byteSize" to safeByteSize,
                    "width" to safeWidth,
                    "height" to safeHeight,
                    "createdAt" to FieldValue.serverTimestamp()
                )

                val shouldIncrementGuest = !skipGuestShotIncrement && currentShotsTaken < maxShots
                val batch = db.batch()
                batch.set(photoRef, photoData)
                batch.set(payloadRef, payloadData)
                batch.set(userPhotoRef, userPhotoData)
                batch.update(
                    eventRef,
                    mapOf(
                        "totalPhotosCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (shouldIncrementGuest) {
                    batch.update(
                        guestRef,
                        mapOf(
                            "shotsTaken" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                try {
                    batch.commit().await()
                } catch (batchErr: FirebaseFirestoreException) {
                    val latestEvent = runCatching { eventRef.get(Source.SERVER).await() }.getOrNull()
                    if (latestEvent != null && !latestEvent.exists()) {
                        throw IllegalStateException("EVENT_DELETED: Event roll $code no longer exists")
                    }
                    // Decoupled core 3-doc batch fallback if counter updates caused permission/contention failure
                    val shouldFallback = batchErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        batchErr.code == FirebaseFirestoreException.Code.ABORTED ||
                        batchErr.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                        batchErr.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
                    if (shouldFallback) {
                        val coreBatch = db.batch()
                        coreBatch.set(photoRef, photoData)
                        coreBatch.set(payloadRef, payloadData)
                        coreBatch.set(userPhotoRef, userPhotoData)
                        try {
                            coreBatch.commit().await()
                        } catch (coreErr: FirebaseFirestoreException) {
                            val checkAfter = runCatching { eventRef.get(Source.SERVER).await() }.getOrNull()
                            if (checkAfter != null && !checkAfter.exists()) {
                                throw IllegalStateException("EVENT_DELETED: Event roll $code no longer exists")
                            }
                            throw IllegalStateException(
                                "Firestore upload rejected (${coreErr.code.name}): ${coreErr.localizedMessage ?: "Retry"}"
                            )
                        }
                        runCatching {
                            eventRef.update(
                                mapOf(
                                    "totalPhotosCount" to FieldValue.increment(1L),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                        if (shouldIncrementGuest) {
                            runCatching {
                                guestRef.update(
                                    mapOf(
                                        "shotsTaken" to FieldValue.increment(1L),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                ).await()
                            }
                        }
                    } else {
                        throw batchErr
                    }
                }
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Upload timed out — will retry automatically"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, photoPath)
            Result.failure(e)
        }
    }

    suspend fun toggleLike(eventCode: String, photoId: String, shouldLike: Boolean): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val photoPath = "events/$code/photos/$photoId"
        return try {
            val uid = requireUserId()
            val photoRef = db.collection("events").document(code)
                .collection("photos").document(photoId)
            val likeRef = photoRef.collection("likes").document(uid)
            val userLikeRef = db.collection("users").document(uid)
                .collection("eventLikes").document(photoId)

            val existingLike = likeRef.get().await()
            if (shouldLike && existingLike.exists()) return Result.success(Unit)
            if (!shouldLike && !existingLike.exists()) return Result.success(Unit)

            val batch = db.batch()
            if (shouldLike) {
                batch.set(
                    likeRef,
                    mapOf(
                        "guestUid" to uid,
                        "eventCode" to code,
                        "photoId" to photoId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    userLikeRef,
                    mapOf(
                        "eventCode" to code,
                        "photoId" to photoId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    photoRef,
                    mapOf(
                        "likeCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.delete(likeRef)
                batch.delete(userLikeRef)
                batch.update(
                    photoRef,
                    mapOf(
                        "likeCount" to FieldValue.increment(-1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, photoPath)
            Result.failure(e)
        }
    }

    suspend fun fetchFullResBytes(
        eventCode: String,
        photoId: String,
        knownFullUrl: String = ""
    ): Result<ByteArray> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photoPayloads/$photoId"
        return try {
            requireUserId()
            val directUrl = knownFullUrl.trim()
            if (directUrl.startsWith("https://", ignoreCase = true)) {
                val downloaded = runCatching { downloadHttpsBytes(directUrl) }.getOrNull()
                if (downloaded != null && downloaded.isNotEmpty()) {
                    return Result.success(downloaded)
                }
            }
            val payloadRef = db.collection("events").document(code)
                .collection("photoPayloads").document(photoId)
            val snap = try {
                payloadRef.get().await()
            } catch (err: FirebaseFirestoreException) {
                if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val fallbackNick = auth.currentUser?.displayName?.ifBlank { "Guest" } ?: "Guest"
                    ensureGuestMembership(code, fallbackNick)
                    payloadRef.get().await()
                } else {
                    throw err
                }
            }
            val doc = snap.toObject(
                PhotoPayloadDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            when {
                doc != null && doc.fullUrl.startsWith("https://", ignoreCase = true) -> {
                    val bytes = downloadHttpsBytes(doc.fullUrl)
                    Result.success(bytes)
                }
                doc != null && doc.fullBase64.isNotBlank() -> {
                    val bytes = withContext(Dispatchers.Default) {
                        Base64.decode(doc.fullBase64, Base64.DEFAULT)
                    }
                    Result.success(bytes)
                }
                else -> Result.failure(IllegalStateException("High-resolution film print not found"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    private suspend fun downloadHttpsBytes(urlStr: String): ByteArray = withContext(Dispatchers.IO) {
        require(urlStr.startsWith("https://", ignoreCase = true)) { "Only HTTPS cloud URLs are allowed" }
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code downloading image")
            }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun updateRevealSettings(
        eventCode: String,
        revealMode: RevealMode,
        revealAtEpochMs: Long
    ): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code"
        return try {
            requireUserId()
            db.collection("events").document(code)
                .update(
                    mapOf(
                        "revealMode" to revealMode.name,
                        "revealAtEpochMs" to if (revealMode == RevealMode.SCHEDULED) revealAtEpochMs.coerceAtLeast(0L) else 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateEventCover(
        eventCode: String,
        coverBase64: String
    ): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code"
        val safeCover = coverBase64.take(155_000)
        return try {
            val uid = requireUserId()
            db.collection("events").document(code)
                .update(
                    mapOf(
                        "coverBase64" to safeCover,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            runCatching {
                db.collection("users").document(uid)
                    .collection("joinedEvents").document(code)
                    .update(
                        mapOf(
                            "coverBase64" to safeCover,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setPhotoHiddenByHost(
        eventCode: String,
        photoId: String,
        hidden: Boolean
    ): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photos/$photoId"
        return try {
            requireUserId()
            db.collection("events").document(code)
                .collection("photos").document(photoId)
                .update(
                    mapOf(
                        "hiddenByHost" to hidden,
                        "feedKey" to if (hidden) "${code}_HIDDEN" else "${code}_VISIBLE",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchHostGuestCount(eventCode: String): Result<Int> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/guests"
        return try {
            val uid = requireUserId()
            val query = db.collection("events").document(code)
                .collection("guests")
                .whereEqualTo("hostUid", uid)
            val count = runCatching {
                query.count().get(AggregateSource.SERVER).await().count.toInt()
            }.getOrElse {
                query.get().await().size()
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchHostPhotoCount(eventCode: String): Result<Long> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photos"
        return try {
            val uid = requireUserId()
            val query = db.collection("events").document(code)
                .collection("photos")
                .whereEqualTo("hostUid", uid)
            val count = runCatching {
                query.count().get(AggregateSource.SERVER).await().count
            }.getOrElse {
                query.limit(200L).get().await().size().toLong()
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchAllVisiblePhotosForExport(eventCode: String): Result<List<EventPhotoDoc>> {
        val code = normalizeEventCode(eventCode)
        val path = "events/$code/photos"
        return try {
            requireUserId()
            val all = mutableListOf<EventPhotoDoc>()
            var cursor: DocumentSnapshot? = null
            while (true) {
                var query = db.collection("events").document(code)
                    .collection("photos")
                    .whereEqualTo("feedKey", "${code}_VISIBLE")
                if (cursor != null) {
                    query = query.startAfter(cursor)
                }
                val snap = query.limit(40L).get().await()
                val batchDocs = snap.toObjects(
                    EventPhotoDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                all.addAll(batchDocs)
                if (snap.documents.size < 40) break
                cursor = snap.documents.last()
            }
            Result.success(all)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEventRoll(eventCode: String, deleteForEveryone: Boolean): Result<Unit> {
        val code = normalizeEventCode(eventCode)
        val path = if (deleteForEveryone) "events/$code" else "users/joinedEvents/$code"
        return try {
            val uid = requireUserId()
            if (deleteForEveryone) {
                val eventRef = db.collection("events").document(code)
                val eventSnap = withTimeout(12_000L) {
                    runCatching { eventRef.get(Source.SERVER).await() }.getOrElse { eventRef.get().await() }
                }
                if (eventSnap.exists() && eventSnap.getString("hostUid") == uid) {
                    // 1. Delete event photos, full-res payloads, and host's personal photo records
                    var keepCleaningPhotos = true
                    var photoGuard = 0
                    while (keepCleaningPhotos && photoGuard < 150) {
                        photoGuard++
                        val photosSnap = withTimeout(12_000L) {
                            eventRef.collection("photos")
                                .whereEqualTo("hostUid", uid)
                                .limit(40L)
                                .get()
                                .await()
                        }
                        if (photosSnap.isEmpty) {
                            keepCleaningPhotos = false
                        } else {
                            val batch = db.batch()
                            val storagePathsToDelete = mutableListOf<String>()
                            for (docSnap in photosSnap.documents) {
                                batch.delete(docSnap.reference)
                                batch.delete(eventRef.collection("photoPayloads").document(docSnap.id))
                                val guestUid = docSnap.getString("guestUid").orEmpty()
                                if (guestUid == uid) {
                                    batch.delete(
                                        db.collection("users").document(uid)
                                            .collection("photos").document(docSnap.id)
                                    )
                                }
                                val storagePath = docSnap.getString("storagePath").orEmpty()
                                if (storagePath.isNotBlank()) {
                                    storagePathsToDelete.add(storagePath)
                                    storagePathsToDelete.add(storagePath.replace("_full.", "_thumb."))
                                }
                            }
                            try {
                                withTimeout(12_000L) { batch.commit().await() }
                            } catch (batchErr: Exception) {
                                Log.w(TAG, "Batch photo cleanup fallback to per-doc delete for $code: ${batchErr.message}")
                                for (docSnap in photosSnap.documents) {
                                    runCatching { docSnap.reference.delete().await() }
                                    runCatching { eventRef.collection("photoPayloads").document(docSnap.id).delete().await() }
                                    if (docSnap.getString("guestUid") == uid) {
                                        runCatching {
                                            db.collection("users").document(uid)
                                                .collection("photos").document(docSnap.id)
                                                .delete()
                                                .await()
                                        }
                                    }
                                }
                            }
                            for (sp in storagePathsToDelete) {
                                runCatching { storageOrNull?.reference?.child(sp)?.delete()?.await() }
                            }
                            if (photosSnap.size() < 40) keepCleaningPhotos = false
                        }
                    }

                    // 2. Delete all guest membership records before deleting the parent event document
                    var keepCleaningGuests = true
                    var guestGuard = 0
                    while (keepCleaningGuests && guestGuard < 50) {
                        guestGuard++
                        val guestsSnap = withTimeout(12_000L) {
                            eventRef.collection("guests")
                                .whereEqualTo("hostUid", uid)
                                .limit(100L)
                                .get()
                                .await()
                        }
                        if (guestsSnap.isEmpty) {
                            keepCleaningGuests = false
                        } else {
                            val guestBatch = db.batch()
                            for (guestDoc in guestsSnap.documents) {
                                guestBatch.delete(guestDoc.reference)
                            }
                            try {
                                withTimeout(12_000L) { guestBatch.commit().await() }
                            } catch (guestBatchErr: Exception) {
                                Log.w(TAG, "Batch guest cleanup fallback for $code: ${guestBatchErr.message}")
                                for (guestDoc in guestsSnap.documents) {
                                    runCatching { guestDoc.reference.delete().await() }
                                }
                            }
                            if (guestsSnap.size() < 100) keepCleaningGuests = false
                        }
                    }

                    // 3. Delete the event document itself (do not swallow errors so callers stay honest)
                    withTimeout(12_000L) { eventRef.delete().await() }
                }
            }
            // Remove the event roll from the user's joinedEvents list
            withTimeout(12_000L) {
                db.collection("users").document(uid)
                    .collection("joinedEvents").document(code)
                    .delete()
                    .await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Delete timed out. Check connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "SnapRollRepository"
        private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val ID_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
        private val secureRandom = SecureRandom()

        fun normalizeEventCode(raw: String): String =
            raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "")

        fun generateEventCode(): String {
            return buildString(6) {
                repeat(6) { append(CODE_CHARS[secureRandom.nextInt(CODE_CHARS.length)]) }
            }
        }

        fun generateSortablePhotoId(): String {
            val invertedTs = (9_999_999_999_999L - System.currentTimeMillis()).coerceAtLeast(0L)
            val suffix = buildString(6) {
                repeat(6) { append(ID_CHARS[secureRandom.nextInt(ID_CHARS.length)]) }
            }
            return "${invertedTs.toString().padStart(13, '0')}_$suffix"
        }

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
