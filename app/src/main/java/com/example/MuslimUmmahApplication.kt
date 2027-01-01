package com.example

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import com.example.data.notification.FcmTokenRegistrar
import com.example.data.notification.FcmNotificationChannel

class MuslimUmmahApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
                Log.d("MuslimUmmahApp", "FirebaseApp initialized successfully in Application.onCreate")
            } else {
                Log.d("MuslimUmmahApp", "FirebaseApp already initialized by content provider")
            }
            // Register FCM token whenever a user is signed in, including app relaunches.
            FirebaseAuth.getInstance().addAuthStateListener { auth ->
                val uid = auth.currentUser?.uid
                val prefs = getSharedPreferences("muslim_ummah_fcm_registration", MODE_PRIVATE)
                val previousUid = prefs.getString("registered_uid", null)
                if (uid == null) {
                    if (!previousUid.isNullOrBlank()) {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            FcmTokenRegistrar.unregister(this, previousUid, token)
                        }
                    }
                    return@addAuthStateListener
                }
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        FcmTokenRegistrar.register(this, uid, token)
                    }
                    .addOnFailureListener { error ->
                        Log.w("MuslimUmmahApp", "Could not obtain FCM token: ${error.message}")
                    }
            }
            // Initialize real Google Play Billing architecture safely
            com.example.data.subscription.PlayBillingManager.initialize(this)
        } catch (e: Throwable) {
            Log.e("MuslimUmmahApp", "Failed to initialize FirebaseApp: ${e.message}", e)
        }
    }
}
