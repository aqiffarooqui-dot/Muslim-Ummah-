package com.example.data.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import com.example.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AppUpdateInfo(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latestVersion: String = "1.0.0",
    val whatsNew: List<String> = emptyList(),
    val downloadUrl: String? = null,
    val isMandatory: Boolean = false,
    val hasUpdate: Boolean = false
)

object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    private val currentVersion: String get() = BuildConfig.VERSION_NAME

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val scope = CoroutineScope(Dispatchers.IO)
    private val httpClient by lazy { OkHttpClient() }

    private val _updateState = MutableStateFlow(AppUpdateInfo(currentVersion = currentVersion))
    val updateState: StateFlow<AppUpdateInfo> = _updateState.asStateFlow()

    init {
        listenForRemoteUpdates()
        fetchPublishedUpdateConfig()
    }

    /**
     * Public OTA metadata is published alongside signed APK releases by the
     * release workflow in muslim-ummah-main. Firestore remains supported as a
     * secondary/admin override, while this endpoint keeps releases working
     * without requiring a Firebase service-account secret.
     */
    private fun fetchPublishedUpdateConfig() {
        scope.launch {
            try {
                val request = Request.Builder()
                    .url("https://raw.githubusercontent.com/aqiffarooqui-dot/muslim-ummah-main/main/update.json")
                    .header("Cache-Control", "no-cache")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "OTA metadata request failed: HTTP ${response.code}")
                        return@launch
                    }
                    val body = response.body?.string()
                    if (body.isNullOrBlank()) return@launch
                    val config = JSONObject(body)
                    val latest = config.optString("latestVersion", currentVersion)
                    val url = config.optString("downloadUrl").takeIf { it.isNotBlank() }
                    val mandatory = config.optBoolean("isMandatory", false)
                    val notesJson = config.optJSONArray("whatsNew")
                    val notes = buildList {
                        if (notesJson != null) {
                            for (index in 0 until notesJson.length()) {
                                notesJson.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                    val newer = isVersionNewer(currentVersion, latest) && !url.isNullOrBlank()
                    _updateState.value = AppUpdateInfo(
                        currentVersion = currentVersion,
                        latestVersion = latest,
                        whatsNew = notes,
                        downloadUrl = url,
                        isMandatory = mandatory,
                        hasUpdate = newer
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not fetch published OTA metadata: ${e.message}")
            }
        }
    }

    private fun listenForRemoteUpdates() {
        try {
            firestore.collection("configuration").document("app_update")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Error fetching update config: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot != null && snapshot.exists()) {
                        val latest = snapshot.getString("latestVersion") ?: currentVersion
                        val url = snapshot.getString("downloadUrl")
                        val mandatory = snapshot.getBoolean("isMandatory") ?: false
                        val notes = snapshot.get("whatsNew") as? List<*>
                        val notesList = notes?.mapNotNull { it?.toString() } ?: emptyList()

                        val isNewer = isVersionNewer(currentVersion, latest) && !url.isNullOrBlank()

                        _updateState.value = AppUpdateInfo(
                            currentVersion = currentVersion,
                            latestVersion = latest,
                            whatsNew = notesList,
                            downloadUrl = url,
                            isMandatory = mandatory,
                            hasUpdate = isNewer
                        )
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "Could not initialize update listener: ${e.message}")
        }
    }

    private fun isVersionNewer(current: String, candidate: String): Boolean {
        return try {
            val curParts = current.split(".").map { it.toIntOrNull() ?: 0 }
            val canParts = candidate.split(".").map { it.toIntOrNull() ?: 0 }
            val length = maxOf(curParts.size, canParts.size)

            for (i in 0 until length) {
                val c = curParts.getOrElse(i) { 0 }
                val target = canParts.getOrElse(i) { 0 }
                if (target > c) return true
                if (target < c) return false
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun launchUpdate(context: Context, url: String?) {
        if (url.isNullOrBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch update URL: $url", e)
        }
    }

    fun dismissUpdate() {
        _updateState.value = _updateState.value.copy(hasUpdate = false)
    }
}
