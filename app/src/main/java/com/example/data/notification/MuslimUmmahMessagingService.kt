package com.example.data.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives FCM messages and keeps the signed-in user's device token registered.
 * Sending messages is deliberately server-side only; no FCM credentials belong in the APK.
 */
class MuslimUmmahMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            FcmTokenRegistrar.register(applicationContext, uid, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title
            ?: message.data["title"]
            ?: "Muslim Ummah"
        val body = message.notification?.body
            ?: message.data["body"]
            ?: message.data["message"]
            ?: return
        showNotification(title, body, message.data["announcementId"])
    }

    private fun showNotification(title: String, body: String, announcementId: String?) {
        createNotificationChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            announcementId?.let { putExtra("announcementId", it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            announcementId?.hashCode() ?: System.currentTimeMillis().toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            NotificationManagerCompat.from(this)
                .notify(announcementId?.hashCode() ?: System.currentTimeMillis().toInt(), notification)
        } catch (error: SecurityException) {
            android.util.Log.w(TAG, "Notification permission is not granted", error)
        }
    }

    private fun createNotificationChannel() {
        FcmNotificationChannel.ensure(this)
    }

    companion object {
        private const val TAG = "MuslimUmmahFCM"
        private const val CHANNEL_ID = FcmNotificationChannel.CHANNEL_ID
    }
}

object FcmNotificationChannel {
    const val CHANNEL_ID = "muslim_ummah_updates"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Muslim Ummah updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Announcements and important updates from Muslim Ummah"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}


/**
 * Keeps one current FCM token per signed-in account and removes stale token
 * registrations when an account changes or Firebase rotates the device token.
 */
object FcmTokenRegistrar {
    private const val PREFS = "muslim_ummah_fcm_registration"
    private const val KEY_UID = "registered_uid"
    private const val KEY_TOKEN = "registered_token"

    fun register(context: Context, uid: String, token: String) {
        if (uid.isBlank() || token.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldUid = prefs.getString(KEY_UID, null)
        val oldToken = prefs.getString(KEY_TOKEN, null)
        val firestore = FirebaseFirestore.getInstance()

        val writeCurrent = {
            firestore.collection("users")
                .document(uid)
                .collection("deviceTokens")
                .document(token)
                .set(
                    mapOf(
                        "token" to token,
                        "platform" to "android",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .addOnSuccessListener {
                    prefs.edit().putString(KEY_UID, uid).putString(KEY_TOKEN, token).apply()
                }
                .addOnFailureListener { error ->
                    android.util.Log.w("MuslimUmmahFCM", "Token registration failed: ${error.message}")
                }
        }

        if (!oldUid.isNullOrBlank() && !oldToken.isNullOrBlank() &&
            (oldUid != uid || oldToken != token)
        ) {
            firestore.collection("users").document(oldUid)
                .collection("deviceTokens").document(oldToken)
                .delete()
                .addOnCompleteListener { writeCurrent() }
        } else {
            writeCurrent()
        }
    }

    suspend fun unregisterBeforeSignOut(context: Context, uid: String) {
        if (uid.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val storedUid = prefs.getString(KEY_UID, null)
        val storedToken = prefs.getString(KEY_TOKEN, null)
        val currentToken = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        val tokens = buildList {
            if (storedUid == uid) {
                storedToken?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            currentToken?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.distinct()

        val firestore = FirebaseFirestore.getInstance()
        for (token in tokens) {
            firestore.collection("users").document(uid)
                .collection("deviceTokens").document(token)
                .delete().await()
        }
        if (storedUid == uid) {
            prefs.edit().remove(KEY_UID).remove(KEY_TOKEN).apply()
        }
    }

    fun unregister(context: Context, uid: String, currentToken: String?) {
        if (uid.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val storedUid = prefs.getString(KEY_UID, null)
        val storedToken = prefs.getString(KEY_TOKEN, null)
        val token = storedToken?.takeIf { it.isNotBlank() } ?: currentToken?.takeIf { it.isNotBlank() }
        if (storedUid != uid || token.isNullOrBlank()) return

        FirebaseFirestore.getInstance()
            .collection("users").document(uid)
            .collection("deviceTokens").document(token)
            .delete()
            .addOnCompleteListener {
                prefs.edit().remove(KEY_UID).remove(KEY_TOKEN).apply()
            }
    }
}
