package com.example.data.sync

import android.util.Log
import com.example.data.local.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object FirebaseSyncManager {
    private const val TAG = "FirebaseSync"
    private val firestore by lazy { FirebaseFirestore.getInstance() }

    /**
     * Creates or updates the user profile document in Firestore at users/{uid}
     */
    suspend fun syncUserProfile(user: AppUser): Result<Unit> = withContext(Dispatchers.IO) {
        if (user.uid.isBlank()) {
            return@withContext Result.failure(Exception("Cannot sync user profile without valid UID"))
        }

        try {
            val isVerifiedOwnerAdmin = user.email.equals("aqiffarooqui@gmail.com", ignoreCase = true) &&
                FirebaseAuth.getInstance().currentUser?.isEmailVerified == true
            val userDocRef = firestore.collection("users").document(user.uid)
            val snapshot = userDocRef.get().await()

            if (!snapshot.exists()) {
                val newProfile = hashMapOf(
                    "uid" to user.uid,
                    "displayName" to user.displayName,
                    "email" to user.email,
                    "photoUrl" to user.photoUrl,
                    "isPremium" to (isVerifiedOwnerAdmin || user.isPremium),
                    "planType" to if (isVerifiedOwnerAdmin) "Admin Access" else user.planType,
                    "role" to if (isVerifiedOwnerAdmin) "ADMIN" else user.role,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
                userDocRef.set(newProfile).await()
                Log.d(TAG, "Created new Firestore user profile for UID: ${user.uid}")
            } else {
                val updates = hashMapOf<String, Any>(
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                    "displayName" to user.displayName,
                    "photoUrl" to user.photoUrl
                )
                if (isVerifiedOwnerAdmin) {
                    updates["role"] = "ADMIN"
                    updates["isPremium"] = true
                    updates["planType"] = "Admin Access"
                }
                userDocRef.set(updates, SetOptions.merge()).await()
                Log.d(TAG, "Updated lastLoginAt for Firestore user UID: ${user.uid}")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync user profile: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Loads server-controlled role and entitlement from users/{uid}.
     * Client login payloads are never trusted for admin status.
     */
    suspend fun applyServerUserProfile(user: AppUser): AppUser = withContext(Dispatchers.IO) {
        if (user.uid.isBlank()) return@withContext user.copy(role = "USER", isPremium = false, planType = "Free")
        try {
            val isVerifiedOwnerAdmin = user.email.equals("aqiffarooqui@gmail.com", ignoreCase = true) &&
                FirebaseAuth.getInstance().currentUser?.isEmailVerified == true
            val snapshot = firestore.collection("users").document(user.uid).get().await()
            if (!snapshot.exists()) {
                return@withContext user.copy(
                    role = if (isVerifiedOwnerAdmin) "ADMIN" else "USER",
                    isPremium = isVerifiedOwnerAdmin,
                    planType = if (isVerifiedOwnerAdmin) "Admin Access" else "Free"
                )
            }
            val storedRole = snapshot.getString("role")?.uppercase()?.takeIf { it == "ADMIN" } ?: "USER"
            val role = if (isVerifiedOwnerAdmin) "ADMIN" else storedRole
            val rawIsPremium = snapshot.getBoolean("isPremium") == true
            val expiresAt = snapshot.getLong("expiresAt")
            val isExpired = expiresAt != null && expiresAt > 0 && expiresAt < System.currentTimeMillis()
            val isPremium = (role == "ADMIN" || rawIsPremium) && !isExpired
            val planType = if (isPremium) {
                snapshot.getString("planType")?.takeIf { !it.contains("Lifetime", ignoreCase = true) }
                    ?: if (role == "ADMIN") "1 Year" else "1 Month"
            } else "Free"
            user.copy(role = role, isPremium = isPremium, planType = planType, expiresAt = expiresAt)
        } catch (e: Exception) {
            Log.w(TAG, "Could not load server user profile: ${e.message}")
            user.copy(role = "USER", isPremium = false, planType = "Free")
        }
    }
    /**
     * Syncs Quran reading position to users/{uid}/quran/position
     */
    suspend fun saveQuranPosition(uid: String, position: QuranReadingPosition) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docRef = firestore.collection("users").document(uid)
                .collection("quran").document("position")
            val data = hashMapOf(
                "surahNumber" to position.surahNumber,
                "ayahNumber" to position.ayahNumber,
                "surahName" to position.surahName,
                "paraNumber" to position.paraNumber,
                "timestamp" to position.timestamp
            )
            docRef.set(data, SetOptions.merge()).await()
            Log.d(TAG, "Synced Quran reading position to cloud")
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing Quran position: ${e.message}")
        }
    }

    /**
     * Syncs Hadith reading position to users/{uid}/hadith/position
     */
    suspend fun saveHadithPosition(uid: String, position: HadithReadingPosition) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docRef = firestore.collection("users").document(uid)
                .collection("hadith").document("position")
            val data = hashMapOf(
                "bookId" to position.bookId,
                "bookName" to position.bookName,
                "chapterName" to position.chapterName,
                "hadithId" to position.hadithId,
                "hadithNumber" to position.hadithNumber,
                "timestamp" to position.timestamp
            )
            docRef.set(data, SetOptions.merge()).await()
            Log.d(TAG, "Synced Hadith reading position to cloud")
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing Hadith position: ${e.message}")
        }
    }

    /**
     * Syncs a bookmark to users/{uid}/bookmarks/{bookmarkId}
     */
    suspend fun saveBookmark(uid: String, bookmark: Bookmark) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docId = "${bookmark.type}_${bookmark.referenceId}_${bookmark.secondaryId}"
            val docRef = firestore.collection("users").document(uid)
                .collection("bookmarks").document(docId)
            val data = hashMapOf(
                "type" to bookmark.type,
                "referenceId" to bookmark.referenceId,
                "secondaryId" to bookmark.secondaryId,
                "title" to bookmark.title,
                "subtitle" to bookmark.subtitle,
                "timestamp" to bookmark.timestamp
            )
            docRef.set(data, SetOptions.merge()).await()
            Log.d(TAG, "Synced bookmark $docId to cloud")
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing bookmark: ${e.message}")
        }
    }

    /**
     * Deletes a bookmark from users/{uid}/bookmarks/{bookmarkId}
     */
    suspend fun deleteBookmark(uid: String, type: String, refId: Int, secId: Int) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docId = "${type}_${refId}_${secId}"
            firestore.collection("users").document(uid)
                .collection("bookmarks").document(docId)
                .delete().await()
            Log.d(TAG, "Deleted cloud bookmark $docId")
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting cloud bookmark: ${e.message}")
        }
    }

    /**
     * Syncs a Quran study note to users/{uid}/quran_notes/{noteId}
     */
    suspend fun saveQuranNote(uid: String, note: QuranNote) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docId = "${note.surahNumber}_${note.ayahNumber}"
            val docRef = firestore.collection("users").document(uid)
                .collection("quran_notes").document(docId)
            val data = hashMapOf(
                "surahNumber" to note.surahNumber,
                "ayahNumber" to note.ayahNumber,
                "surahName" to note.surahName,
                "noteText" to note.noteText,
                "timestamp" to note.timestamp
            )
            docRef.set(data, SetOptions.merge()).await()
            Log.d(TAG, "Synced Quran note $docId to cloud")
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing Quran note: ${e.message}")
        }
    }

    /**
     * Syncs a Hadith study note to users/{uid}/hadith_notes/{noteId}
     */
    suspend fun saveHadithNote(uid: String, note: HadithNote) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val docId = "${note.bookId}_${note.hadithId}"
            val docRef = firestore.collection("users").document(uid)
                .collection("hadith_notes").document(docId)
            val data = hashMapOf(
                "bookId" to note.bookId,
                "hadithId" to note.hadithId,
                "noteText" to note.noteText,
                "timestamp" to note.timestamp
            )
            docRef.set(data, SetOptions.merge()).await()
            Log.d(TAG, "Synced Hadith note $docId to cloud")
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing Hadith note: ${e.message}")
        }
    }

    /**
     * Bi-directional timestamp-aware synchronization:
     * Restores newer cloud records locally and pushes newer local records to Firestore.
     * Same-key records are compared by timestamp; equal timestamps are left unchanged.
     */
    suspend fun pullAndSyncAllData(uid: String, repository: MuslimRepository) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            Log.d(TAG, "Starting bi-directional cloud synchronization for UID: $uid")

            // 1. Quran Reading Position
            val cloudQuranDoc = firestore.collection("users").document(uid)
                .collection("quran").document("position")
                .get().await()

            val localQuranPos = repository.getQuranReadingPositionDirect()

            if (cloudQuranDoc.exists()) {
                val cloudTime = cloudQuranDoc.getLong("timestamp") ?: 0L
                val localTime = localQuranPos?.timestamp ?: 0L

                if (cloudTime > localTime) {
                    val restoredPos = QuranReadingPosition(
                        id = 1,
                        surahNumber = cloudQuranDoc.getLong("surahNumber")?.toInt() ?: 1,
                        ayahNumber = cloudQuranDoc.getLong("ayahNumber")?.toInt() ?: 1,
                        surahName = cloudQuranDoc.getString("surahName") ?: "Al-Fatihah",
                        paraNumber = cloudQuranDoc.getLong("paraNumber")?.toInt() ?: 1,
                        timestamp = cloudTime
                    )
                    repository.saveQuranReadingPosition(restoredPos)
                    Log.d(TAG, "Restored Quran position from cloud: Surah ${restoredPos.surahName} Ayah ${restoredPos.ayahNumber}")
                } else if (localQuranPos != null && localTime > cloudTime) {
                    saveQuranPosition(uid, localQuranPos)
                }
            } else if (localQuranPos != null) {
                saveQuranPosition(uid, localQuranPos)
            }

            // 2. Hadith Reading Position
            val cloudHadithDoc = firestore.collection("users").document(uid)
                .collection("hadith").document("position")
                .get().await()

            val localHadithPos = repository.getHadithReadingPositionDirect()

            if (cloudHadithDoc.exists()) {
                val cloudTime = cloudHadithDoc.getLong("timestamp") ?: 0L
                val localTime = localHadithPos?.timestamp ?: 0L

                if (cloudTime > localTime) {
                    val restoredPos = HadithReadingPosition(
                        id = 1,
                        bookId = cloudHadithDoc.getString("bookId") ?: "bukhari",
                        bookName = cloudHadithDoc.getString("bookName") ?: "Sahih al-Bukhari",
                        chapterName = cloudHadithDoc.getString("chapterName") ?: "Revelation",
                        hadithId = cloudHadithDoc.getLong("hadithId")?.toInt() ?: 1,
                        hadithNumber = cloudHadithDoc.getString("hadithNumber") ?: "Hadith 1",
                        timestamp = cloudTime
                    )
                    repository.saveHadithReadingPosition(restoredPos)
                    Log.d(TAG, "Restored Hadith position from cloud: ${restoredPos.bookName} ${restoredPos.hadithNumber}")
                } else if (localHadithPos != null && localTime > cloudTime) {
                    saveHadithPosition(uid, localHadithPos)
                }
            } else if (localHadithPos != null) {
                saveHadithPosition(uid, localHadithPos)
            }

            // 3. Bookmarks
            val cloudBookmarks = firestore.collection("users").document(uid)
                .collection("bookmarks").get().await()
            val localBookmarks = repository.getAllBookmarksList()

            // Merge cloud bookmarks into local
            for (doc in cloudBookmarks.documents) {
                val type = doc.getString("type") ?: continue
                val refId = doc.getLong("referenceId")?.toInt() ?: 0
                val secId = doc.getLong("secondaryId")?.toInt() ?: 0
                val title = doc.getString("title") ?: ""
                val subtitle = doc.getString("subtitle") ?: ""
                val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()

                val localBookmark = localBookmarks.firstOrNull {
                    it.type == type && it.referenceId == refId && it.secondaryId == secId
                }
                when {
                    localBookmark == null -> repository.insertBookmark(
                        Bookmark(
                            type = type,
                            referenceId = refId,
                            secondaryId = secId,
                            title = title,
                            subtitle = subtitle,
                            timestamp = timestamp
                        )
                    )
                    timestamp > localBookmark.timestamp -> {
                        repository.updateBookmark(
                            type = type,
                            refId = refId,
                            secId = secId,
                            title = title,
                            subtitle = subtitle,
                            timestamp = timestamp
                        )
                    }
                }
            }

            // Push any local bookmarks not yet in cloud
            for (b in localBookmarks) {
                val docId = "${b.type}_${b.referenceId}_${b.secondaryId}"
                val cloudBookmark = cloudBookmarks.documents.firstOrNull { it.id == docId }
                val cloudTimestamp = cloudBookmark?.getLong("timestamp") ?: 0L
                if (cloudBookmark == null || b.timestamp > cloudTimestamp) {
                    saveBookmark(uid, b)
                }
            }

            // 4. Quran Notes
            val cloudQuranNotes = firestore.collection("users").document(uid)
                .collection("quran_notes").get().await()
            val localQuranNotes = repository.getAllQuranNotesList()

            for (doc in cloudQuranNotes.documents) {
                val surahNum = doc.getLong("surahNumber")?.toInt() ?: continue
                val ayahNum = doc.getLong("ayahNumber")?.toInt() ?: continue
                val surahName = doc.getString("surahName") ?: ""
                val noteText = doc.getString("noteText") ?: ""
                val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()

                val localNote = localQuranNotes.firstOrNull {
                    it.surahNumber == surahNum && it.ayahNumber == ayahNum
                }
                when {
                    localNote == null && noteText.isNotBlank() -> repository.addQuranNote(
                        QuranNote(
                            surahNumber = surahNum,
                            ayahNumber = ayahNum,
                            surahName = surahName,
                            noteText = noteText,
                            timestamp = timestamp
                        )
                    )
                    localNote != null && noteText.isNotBlank() && timestamp > localNote.timestamp -> {
                        repository.updateQuranNote(
                            surahNumber = surahNum,
                            ayahNumber = ayahNum,
                            surahName = surahName,
                            noteText = noteText,
                            timestamp = timestamp
                        )
                    }
                }
            }

            for (note in localQuranNotes) {
                val docId = "${note.surahNumber}_${note.ayahNumber}"
                val cloudNote = cloudQuranNotes.documents.firstOrNull { it.id == docId }
                val cloudTimestamp = cloudNote?.getLong("timestamp") ?: 0L
                if (cloudNote == null || note.timestamp > cloudTimestamp) {
                    saveQuranNote(uid, note)
                }
            }

            // 5. Hadith Notes
            val cloudHadithNotes = firestore.collection("users").document(uid)
                .collection("hadith_notes").get().await()
            val localHadithNotes = repository.getAllHadithNotesList()

            for (doc in cloudHadithNotes.documents) {
                val bookId = doc.getString("bookId") ?: continue
                val hadithId = doc.getLong("hadithId")?.toInt() ?: continue
                val noteText = doc.getString("noteText") ?: ""
                val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()

                val localNote = localHadithNotes.firstOrNull {
                    it.bookId == bookId && it.hadithId == hadithId
                }
                when {
                    localNote == null && noteText.isNotBlank() -> repository.addHadithNote(
                        HadithNote(
                            bookId = bookId,
                            hadithId = hadithId,
                            noteText = noteText,
                            timestamp = timestamp
                        )
                    )
                    localNote != null && noteText.isNotBlank() && timestamp > localNote.timestamp -> {
                        repository.updateHadithNote(
                            bookId = bookId,
                            hadithId = hadithId,
                            noteText = noteText,
                            timestamp = timestamp
                        )
                    }
                }
            }

            for (note in localHadithNotes) {
                val docId = "${note.bookId}_${note.hadithId}"
                val cloudNote = cloudHadithNotes.documents.firstOrNull { it.id == docId }
                val cloudTimestamp = cloudNote?.getLong("timestamp") ?: 0L
                if (cloudNote == null || note.timestamp > cloudTimestamp) {
                    saveHadithNote(uid, note)
                }
            }

            // 6. Entitlement & Subscription Sync
            syncUserEntitlementFromCloud(uid, repository)

            Log.d(TAG, "Completed bi-directional cloud synchronization successfully")
        } catch (e: Exception) {
            Log.w(TAG, "Bi-directional sync completed with offline or partial status: ${e.message}")
        }
    }

    /**
     * Pulls the user's current cloud subscription & entitlement from Firestore.
     * Evaluates expiry and updates local database and SubscriptionManager.
     */
    suspend fun syncUserEntitlementFromCloud(uid: String, repository: MuslimRepository) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        try {
            val userDoc = firestore.collection("users").document(uid).get().await()
            if (userDoc.exists()) {
                val email = userDoc.getString("email") ?: ""
                val isPremiumCloud = userDoc.getBoolean("isPremium") ?: false
                val planTypeCloud = userDoc.getString("planType") ?: "Free"
                val expiresAtCloud = userDoc.getLong("expiresAt")
                val entitlementSource = when (userDoc.getString("entitlementSource")) {
                    "GOOGLE_PLAY" -> com.example.data.subscription.EntitlementSource.GOOGLE_PLAY
                    "ADMIN_GRANT" -> com.example.data.subscription.EntitlementSource.ADMIN_GRANT
                    else -> com.example.data.subscription.EntitlementSource.DEFAULT
                }
                val now = System.currentTimeMillis()

                val isStillActive = isPremiumCloud && (expiresAtCloud == null || expiresAtCloud >= now)
                val finalPlan = if (isStillActive) planTypeCloud else "Free"

                // Update local Room user record
                val localUser = repository.getUserByEmail(email)
                if (localUser != null) {
                    repository.updateSubscription(
                        email = email,
                        isPremium = isStillActive,
                        planType = finalPlan,
                        expiresAt = if (isStillActive) expiresAtCloud else null
                    )
                }

                // Expired entitlements are downgraded locally. Protected Firestore
                // entitlement fields are changed only by the trusted server/admin.
                
                // Update runtime SubscriptionManager
                com.example.data.subscription.SubscriptionManager.updateEntitlementForUser(
                    email = email,
                    isPremium = isStillActive,
                    planType = finalPlan,
                    expiresAt = if (isStillActive) expiresAtCloud else null,
                    source = entitlementSource
                )
                Log.d(TAG, "Synced cloud entitlement for $email: isPremium=$isStillActive, plan=$finalPlan")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not fetch cloud entitlement: ${e.message}")
        }
    }

    /**
     * Admin Panel: Activates, extends, or revokes a user's subscription in Firestore.
     * Writes to both users/{uid} and entitlements/{uid} so state persists across devices and app restarts.
     */
    suspend fun grantOrUpdateUserSubscriptionByAdmin(
        adminEmail: String,
        targetEmail: String,
        targetUid: String?,
        isPremium: Boolean,
        planType: String,
        durationDays: Int?,
        expiresAtOverride: Long? = null
    ): Result<Long?> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = targetEmail.trim()
            val now = System.currentTimeMillis()
            val expiresAt: Long? = when {
                !isPremium -> null
                expiresAtOverride != null -> expiresAtOverride
                durationDays != null -> now + (durationDays.toLong() * 24 * 3600 * 1000)
                else -> null
            }

            // Determine UID: use targetUid if provided or search users collection by email
            var resolvedUid = targetUid
            if (resolvedUid.isNullOrBlank()) {
                val querySnap = firestore.collection("users")
                    .whereEqualTo("email", cleanEmail)
                    .limit(1)
                    .get()
                    .await()
                if (!querySnap.isEmpty) {
                    resolvedUid = querySnap.documents[0].id
                }
            }

            val userPayload = hashMapOf<String, Any?>(
                "isPremium" to isPremium,
                "planType" to planType,
                "expiresAt" to expiresAt,
                "entitlementSource" to "ADMIN_GRANT",
                "adminGrantedBy" to adminEmail,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (!resolvedUid.isNullOrBlank()) {
                firestore.collection("users").document(resolvedUid)
                    .set(userPayload, SetOptions.merge()).await()

                val entitlementPayload = hashMapOf<String, Any?>(
                    "userId" to resolvedUid,
                    "email" to cleanEmail,
                    "tier" to com.example.data.subscription.SubscriptionManager.mapPlanNameToTier(planType).name,
                    "isActive" to isPremium,
                    "source" to "ADMIN_GRANT",
                    "planName" to planType,
                    "startDateMillis" to now,
                    "expiresAtMillis" to expiresAt,
                    "grantedBy" to adminEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                firestore.collection("entitlements").document(resolvedUid)
                    .set(entitlementPayload, SetOptions.merge()).await()
            } else {
                // If UID is unknown, create placeholder document under email key
                val safeEmailKey = cleanEmail.replace(".", "_").replace("@", "_")
                firestore.collection("entitlements").document(safeEmailKey)
                    .set(userPayload, SetOptions.merge()).await()
            }

            Log.d(TAG, "Admin ($adminEmail) updated subscription for $cleanEmail -> $planType (expiresAt=$expiresAt)")
            Result.success(expiresAt)
        } catch (e: Exception) {
            Log.e(TAG, "Failed admin subscription update: ${e.message}", e)
            Result.failure(e)
        }
    }
}
