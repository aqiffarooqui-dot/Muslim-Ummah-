package com.example.data.subscription

import com.example.data.notification.FcmPushGateway
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class VerifiedPlayPurchase(
    val productId: String,
    val planName: String,
    val expiryTimeMillis: Long,
    val subscriptionState: String
)

/**
 * Server verification is mandatory before a Play purchase can unlock Premium.
 * The Apps Script relay verifies the token against Google Play Developer API
 * and writes the entitlement to Firestore using server-side credentials.
 */
object PlayPurchaseVerifier {

    suspend fun isConfigured(): Boolean = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val relayUrl = FcmPushGateway.loadRelayUrl().getOrNull()
                ?: return@withContext false
            connection = (URL(relayUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            if (connection.responseCode !in 200..299) return@withContext false
            val responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(responseText).optBoolean("purchaseVerificationEnabled", false)
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun verifyPurchase(
        purchaseToken: String,
        productId: String
    ): Result<VerifiedPlayPurchase> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val relayUrl = FcmPushGateway.loadRelayUrl().getOrThrow()
                ?: return@withContext Result.failure(
                    IllegalStateException("Secure Play purchase verification is not configured.")
                )
            val user = FirebaseAuth.getInstance().currentUser
                ?: return@withContext Result.failure(IllegalStateException("Sign in before restoring or verifying a purchase."))
            val idToken = user.getIdToken(false).await().token
                ?: return@withContext Result.failure(IllegalStateException("Could not refresh Firebase account token."))

            connection = (URL(relayUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject()
                .put("action", "verify_purchase")
                .put("idToken", idToken)
                .put("purchaseToken", purchaseToken)
                .put("productId", productId)
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }

            val statusCode = connection.responseCode
            val responseText = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(responseText) }.getOrNull()
                ?: return@withContext Result.failure(
                    IllegalStateException("Purchase verification service returned an unreadable response (HTTP $statusCode).")
                )
            if (statusCode !in 200..299 || !response.optBoolean("success", false)) {
                return@withContext Result.failure(
                    IllegalStateException(response.optString("error").ifBlank { "Google Play purchase verification failed." })
                )
            }

            val verifiedProductId = response.optString("productId")
            val planName = response.optString("planName")
            val expiry = response.optLong("expiryTimeMillis", 0L)
            val state = response.optString("subscriptionState")
            if (verifiedProductId != productId || planName.isBlank() || expiry <= System.currentTimeMillis()) {
                return@withContext Result.failure(
                    IllegalStateException("Verified purchase response did not match the requested product or active period.")
                )
            }
            Result.success(
                VerifiedPlayPurchase(
                    productId = verifiedProductId,
                    planName = planName,
                    expiryTimeMillis = expiry,
                    subscriptionState = state
                )
            )
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            connection?.disconnect()
        }
    }
}
