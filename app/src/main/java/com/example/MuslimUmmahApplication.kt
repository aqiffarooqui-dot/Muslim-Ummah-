package com.example

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging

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
                val uid = auth.currentUser?.uid ?: return@addAuthStateListener
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        FirebaseFirestore.getInstance()
                            .collection("users")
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
                            .addOnFailureListener { error ->
                                Log.w("MuslimUmmahApp", "FCM token registration failed: ${error.message}")
                            }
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
