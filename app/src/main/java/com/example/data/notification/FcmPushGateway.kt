package com.example.data.notification

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Calls the optional free Google Apps Script relay. The relay verifies the
 * Firebase ID token and owns all service-account credentials; the APK never
 * receives FCM server credentials.
 */
object FcmPushGateway {
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private const val CONFIG_COLLECTION = "configuration"
    private const val CONFIG_DOCUMENT = "fcm_push"

    suspend fun loadRelayUrl(): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val snapshot = firestore.collection(CONFIG_COLLECTION).document(CONFIG_DOCUMENT).get().await()
            Result.success(snapshot.getString("relayUrl")?.trim()?.takeIf { it.isNotEmpty() })
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun saveRelayUrl(relayUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = relayUrl.trim()
            if (cleanUrl.isNotEmpty() &&
                (!cleanUrl.startsWith("https://") || !cleanUrl.contains("script.google.com/macros/s/"))
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException("Enter the deployed Google Apps Script Web App URL ending in /exec.")
                )
            }
            val user = FirebaseAuth.getInstance().currentUser
                ?: return@withContext Result.failure(IllegalStateException("Sign in as admin first."))
            firestore.collection(CONFIG_COLLECTION).document(CONFIG_DOCUMENT)
                .set(
                    mapOf(
                        "relayUrl" to cleanUrl,
                        "updatedBy" to (user.email ?: ""),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            Result.success(Unit)
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun sendAnnouncement(title: String, body: String, announcementId: String): Result<Int> =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val relayUrl = loadRelayUrl().getOrThrow()
                    ?: return@withContext Result.failure(
                        IllegalStateException("Push relay URL is not configured yet.")
                    )
                val user = FirebaseAuth.getInstance().currentUser
                    ?: return@withContext Result.failure(IllegalStateException("Admin session expired. Sign in again."))
                val idToken = user.getIdToken(false).await().token
                    ?: return@withContext Result.failure(IllegalStateException("Could not refresh Firebase admin token."))

                connection = (URL(relayUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 120_000
                    doOutput = true
                    instanceFollowRedirects = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject()
                    .put("idToken", idToken)
                    .put("title", title)
                    .put("body", body)
                    .put("announcementId", announcementId)
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }

                val statusCode = connection.responseCode
                val responseText = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val response = runCatching { JSONObject(responseText) }.getOrNull()
                    ?: return@withContext Result.failure(
                        IllegalStateException("Push relay returned an unreadable response (HTTP $statusCode).")
                    )
                if (statusCode !in 200..299 || !response.optBoolean("success", false)) {
                    return@withContext Result.failure(
                        IllegalStateException(response.optString("error").ifBlank { "Push relay failed (HTTP $statusCode)." })
                    )
                }
                Result.success(response.optInt("sent", 0))
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                connection?.disconnect()
            }
        }
}
