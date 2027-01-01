package com.example.data.feature

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class FeatureStatus { ENABLED, DISABLED, COMING_SOON }

data class AppFeature(
    val id: String,
    val title: String,
    val description: String,
    val status: FeatureStatus
)

object FeatureControlManager {
    const val OWNER_EMAIL = "aqiffarooqui@gmail.com"
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val defaults = listOf(
        AppFeature("home", "Home Dashboard", "Main dashboard, daily inspiration and prayer overview", FeatureStatus.ENABLED),
        AppFeature("prayer_times", "Prayer Times", "Daily prayer schedule and countdown", FeatureStatus.ENABLED),
        AppFeature("qibla", "Qibla Compass", "Direction to the Kaaba", FeatureStatus.ENABLED),
        AppFeature("hadith", "Hadith Library", "Selected Hadith collection", FeatureStatus.ENABLED),
        AppFeature("quran", "Quran", "Quran reading and recitation", FeatureStatus.COMING_SOON),
        AppFeature("ramadan", "Ramadan", "Ramadan tools and calendar", FeatureStatus.ENABLED),
        AppFeature("tasbih", "Digital Tasbih", "Dhikr counter and history", FeatureStatus.ENABLED),
        AppFeature("duas", "Duas & Azkar", "Daily supplications", FeatureStatus.ENABLED),
        AppFeature("names", "99 Names of Allah", "Asma ul Husna", FeatureStatus.ENABLED),
        AppFeature("calendar", "Islamic Calendar", "Hijri calendar and fasting dates", FeatureStatus.ENABLED),
        AppFeature("qada", "Qada Tracker", "Missed prayers and fasting tracker", FeatureStatus.ENABLED),
        AppFeature("journey", "My Journey", "Personal worship dashboard", FeatureStatus.ENABLED),
        AppFeature("ai", "Muslim Ummah AI", "Source-reviewed Islamic learning assistant", FeatureStatus.COMING_SOON),
        AppFeature("subscriptions", "Premium Plans", "Subscription and premium entitlements", FeatureStatus.ENABLED),
        AppFeature("settings", "Settings & Account", "Account preferences, themes and app settings", FeatureStatus.ENABLED),
        AppFeature("announcements", "Announcements", "App-wide notices", FeatureStatus.ENABLED)
    )
    private val _features = MutableStateFlow(defaults)
    val features: StateFlow<List<AppFeature>> = _features.asStateFlow()
    private var listening = false

    @Synchronized fun startListening() {
        if (listening) return
        listening = true
        firestore.collection("configuration").document("feature_flags").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
            val remote = snapshot.get("statuses") as? Map<*, *> ?: return@addSnapshotListener
            _features.value = defaults.map { feature ->
                val raw = remote[feature.id]?.toString()?.uppercase()
                feature.copy(status = runCatching { FeatureStatus.valueOf(raw ?: feature.status.name) }.getOrDefault(feature.status))
            }
        }
    }

    fun publish(featureId: String, status: FeatureStatus, onResult: (Result<Unit>) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user?.email.equals(OWNER_EMAIL, ignoreCase = true).not() || user?.isEmailVerified != true) {
            onResult(Result.failure(IllegalAccessException("Only the verified owner account can manage app features.")))
            return
        }
        firestore.collection("configuration").document("feature_flags")
            .set(mapOf("statuses" to mapOf(featureId to status.name), "updatedBy" to OWNER_EMAIL, "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()), com.google.firebase.firestore.SetOptions.merge())
            .addOnSuccessListener {
                _features.value = _features.value.map { if (it.id == featureId) it.copy(status = status) else it }
                onResult(Result.success(Unit))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }
}
