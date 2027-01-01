package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.feature.AppFeature
import com.example.data.feature.FeatureControlManager
import com.example.data.feature.FeatureStatus
import com.example.data.model.*
import com.example.data.subscription.PremiumEntitlement
import com.example.data.subscription.SubscriptionManager
import com.example.data.subscription.SubscriptionTier
import com.example.data.sync.FirebaseSyncManager
import com.example.data.notification.FcmTokenRegistrar
import com.example.ui.theme.AppThemeType
import com.example.ui.theme.ThemeManager
import com.example.ui.util.AudioPlaybackState
import com.example.ui.util.AudioRecitationPlayer
import com.example.ui.util.CompassSensorManager
import com.example.ui.util.DeviceLocationProvider
import com.example.ui.util.GoogleAuthManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class DailyVerseInspiration(
    val arabic: String,
    val translation: String,
    val reference: String
)

data class PremiumFeatureItem(
    val id: String,
    val title: String,
    val description: String,
    val iconName: String,
    val status: String = "ACTIVE"
)

data class MuslimUiState(
    val selectedCity: CityLocation = PrayerCalculator.POPULAR_CITIES[0], // Mumbai, India
    val calculationMethod: CalculationMethod = CalculationMethod.KARACHI,
    val juristicMethod: JuristicMethod = JuristicMethod.HANAFI,
    val prayerTimes: DailyPrayerTimes? = null,
    val currentHijriDate: HijriDate = HijriCalendarHelper.getHijriDate(),
    val qiblaDirection: Double = 0.0,
    val distanceToKaabaKm: Double = 0.0,
    val compassAzimuth: Float = 0f,
    val isQiblaAligned: Boolean = false,
    val isSensorAvailable: Boolean = true,
    val compassAccuracy: Int = 3, // 3 = SENSOR_STATUS_ACCURACY_HIGH
    val compassOffsetDegrees: Float = 0f,
    val isLocating: Boolean = false,
    // Theme
    val currentTheme: AppThemeType = AppThemeType.EMERALD,
    // Tasbih
    val currentDhikrIndex: Int = 0,
    val tasbihCount: Int = 0,
    val tasbihTarget: Int = 33,
    val tasbihLaps: Int = 0,
    val tasbihVibrationEnabled: Boolean = true,
    // Quran
    val quranSearchQuery: String = "",
    val selectedSurahNumber: Int = 1,
    val selectedReciter: String = "Sheikh Mishary Rashid Alafasy",
    val lastQuranPosition: QuranReadingPosition? = null,
    // Hadith
    val lastHadithPosition: HadithReadingPosition? = null,
    // Khatam
    val khatamProgress: KhatamProgress? = null,
    // Duas
    val duaCategory: String = "All",
    val duaSearchQuery: String = "",
    // Names of Allah
    val nameSearchQuery: String = "",
    // Inspiration
    val dailyVerse: DailyVerseInspiration = DailyVerseInspiration(
        arabic = "إِنَّ الصَّلَاةَ كَانَتْ عَلَى الْمُؤْمِنِينَ كِتَابًا مَّوْقُوتًا",
        translation = "Indeed, prayer has been decreed upon the believers a decree of specified times.",
        reference = "Surah An-Nisa 4:103"
    ),
    val prayerTracker: PrayerTrackerRecord = PrayerTrackerRecord(
        dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    ),
    // Auth & Subscription
    val currentUser: AppUser? = null,
    val isAuthLoading: Boolean = false,
    val authErrorMessage: String? = null,
    val isAuthInitialized: Boolean = false,
    val entitlement: PremiumEntitlement = PremiumEntitlement(tier = SubscriptionTier.FREE, isAdFree = false),
    val isAdmin: Boolean = false,
    val isPremium: Boolean = false,
    val showPaywallModal: Boolean = false,
    val paywallTriggerFeature: String = "",
    val selectedAdhanSound: String = "Makkah Al-Mukarramah Adhan",
    // Qada Prayers & Fasting Tracker (Premium)
    val qadaFajr: Int = 0,
    val qadaDhuhr: Int = 0,
    val qadaAsr: Int = 0,
    val qadaMaghrib: Int = 0,
    val qadaIsha: Int = 0,
    val qadaFasts: Int = 0,
    // Admin management UI state
    val adminUserSearchQuery: String = "",
    val adminFilterPlan: String = "All",
    val appFeatures: List<AppFeature> = FeatureControlManager.features.value,
    val statusMessage: String? = null
)

class MuslimViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        val PREMIUM_FEATURES_CATALOG = listOf(
            PremiumFeatureItem(
                id = "ad_free",
                title = "No Ads in Current Build",
                description = "The current app does not display ads to free or Premium users.",
                iconName = "Block",
                status = "AVAILABLE_TO_ALL"
            ),
            PremiumFeatureItem(
                id = "multiple_reciters",
                title = "Quran Reciters & Offline Audio (Coming Soon)",
                description = "Planned after the complete, verified Quran experience is ready.",
                iconName = "RecordVoiceOver",
                status = "COMING_SOON"
            ),
            PremiumFeatureItem(
                id = "adhan_voices",
                title = "Custom Adhan Voices (Coming Soon)",
                description = "Additional Adhan recordings and custom pre-prayer audio are planned; standard prayer notifications are available now.",
                iconName = "NotificationsActive",
                status = "COMING_SOON"
            ),
            PremiumFeatureItem(
                id = "ramadan_qada",
                title = "Ramadan & Qada Prayer Tracker",
                description = "Suhoor & Iftar live countdowns, missed prayer (Qada) calculator, and fasting logs.",
                iconName = "Restaurant"
            ),
            PremiumFeatureItem(
                id = "qibla_ar",
                title = "Precision Qibla Compass & Calibration",
                description = "True-north correction using local geomagnetic declination, manual calibration offset, and bearing to the Kaaba.",
                iconName = "Explore"
            ),
            PremiumFeatureItem(
                id = "unlimited_tasbih",
                title = "Custom Dhikr & Tasbih History",
                description = "Create personalized Dhikr routines and keep a record of Tasbih activity.",
                iconName = "RadioButtonChecked"
            ),
            PremiumFeatureItem(
                id = "ruqyah_duas",
                title = "Ruqyah Audio & Expanded Dua Commentary (Coming Soon)",
                description = "Additional Ruqyah audio and expanded commentary are planned after source verification.",
                iconName = "VolunteerActivism",
                status = "COMING_SOON"
            )
        )
    }

    private val repository: MuslimRepository
    val audioPlayer = AudioRecitationPlayer(application)
    private val compassManager = CompassSensorManager(application)
    private val compassPrefs = application.getSharedPreferences("muslim_ummah_compass", Context.MODE_PRIVATE)
    private val tasbihPrefs = application.getSharedPreferences("muslim_ummah_tasbih", Context.MODE_PRIVATE)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val _uiState = MutableStateFlow(MuslimUiState())
    val uiState: StateFlow<MuslimUiState> = _uiState.asStateFlow()

    val audioState: StateFlow<AudioPlaybackState> = audioPlayer.playbackState

    val bookmarks: StateFlow<List<Bookmark>>
    val tasbihHistory: StateFlow<List<TasbihRecord>>
    val allUsers: StateFlow<List<AppUser>>
    val quranNotes: StateFlow<List<QuranNote>>
    val hadithNotes: StateFlow<List<HadithNote>>

    private var timerJob: Job? = null
    private var prayerTrackerJob: Job? = null
    private var lastAlarmScheduleFingerprint: String? = null
    private var lastObservedPrayerTrackerDateKey: String? = null

    init {
        val savedCompassOffset = compassPrefs.getFloat("compass_offset_degrees", 0f).coerceIn(-180f, 180f)
        compassManager.setCalibrationOffset(savedCompassOffset)
        _uiState.update { it.copy(compassOffsetDegrees = savedCompassOffset) }

        val savedDhikrIndex = tasbihPrefs.getInt("current_dhikr_index", 0)
            .coerceIn(0, TasbihData.PRESETS.lastIndex)
        val savedTarget = tasbihPrefs.getInt(
            "target",
            TasbihData.PRESETS[savedDhikrIndex].defaultTarget
        ).coerceAtLeast(1)
        _uiState.update {
            it.copy(
                currentDhikrIndex = savedDhikrIndex,
                tasbihCount = tasbihPrefs.getInt("count", 0).coerceIn(0, savedTarget - 1),
                tasbihTarget = savedTarget,
                tasbihLaps = tasbihPrefs.getInt("laps", 0).coerceAtLeast(0),
                tasbihVibrationEnabled = tasbihPrefs.getBoolean("vibration_enabled", true)
            )
        }

        val prayerPrefs = application.getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
        val savedMethod = runCatching {
            CalculationMethod.valueOf(prayerPrefs.getString("calculation_method", CalculationMethod.KARACHI.name) ?: CalculationMethod.KARACHI.name)
        }.getOrDefault(CalculationMethod.KARACHI)
        val savedJuristic = runCatching {
            JuristicMethod.valueOf(prayerPrefs.getString("juristic_method", JuristicMethod.HANAFI.name) ?: JuristicMethod.HANAFI.name)
        }.getOrDefault(JuristicMethod.HANAFI)
        val fallbackCity = PrayerCalculator.POPULAR_CITIES.first()
        val savedCity = if (prayerPrefs.contains("city_latitude") && prayerPrefs.contains("city_longitude")) {
            CityLocation(
                name = prayerPrefs.getString("city_name", fallbackCity.name) ?: fallbackCity.name,
                country = prayerPrefs.getString("city_country", fallbackCity.country) ?: fallbackCity.country,
                latitude = prayerPrefs.getFloat("city_latitude", fallbackCity.latitude.toFloat()).toDouble(),
                longitude = prayerPrefs.getFloat("city_longitude", fallbackCity.longitude.toFloat()).toDouble(),
                timezoneOffsetHours = prayerPrefs.getFloat("city_timezone_offset", fallbackCity.timezoneOffsetHours.toFloat()).toDouble(),
                timezoneId = prayerPrefs.getString("city_timezone_id", fallbackCity.timezoneId)
            )
        } else fallbackCity
        _uiState.update {
            it.copy(
                selectedCity = savedCity,
                calculationMethod = savedMethod,
                juristicMethod = savedJuristic
            )
        }
        val database = AppDatabase.getDatabase(application)
        repository = MuslimRepository(database.muslimDao())

        bookmarks = repository.allBookmarks.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        tasbihHistory = repository.allTasbihRecords.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        allUsers = repository.allUsers.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        quranNotes = repository.allQuranNotes.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        hadithNotes = repository.allHadithNotes.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        viewModelScope.launch {
            repository.seedInitialUsersIfNeeded()
            val currentFbUser = GoogleAuthManager.getCurrentAppUser()
            if (currentFbUser != null) {
                repository.saveUser(currentFbUser)
                checkAndUpdateUserStatus(currentFbUser)
                FirebaseSyncManager.pullAndSyncAllData(currentFbUser.uid, repository)
            } else {
                checkAndUpdateUserStatus(null)
            }
            _uiState.update { it.copy(isAuthInitialized = true) }
        }

        viewModelScope.launch {
            repository.quranReadingPosition.collect { pos ->
                _uiState.update { it.copy(lastQuranPosition = pos) }
            }
        }

        viewModelScope.launch {
            repository.hadithReadingPosition.collect { pos ->
                _uiState.update { it.copy(lastHadithPosition = pos) }
            }
        }

        viewModelScope.launch {
            repository.khatamProgress.collect { progress ->
                _uiState.update { it.copy(khatamProgress = progress) }
            }
        }

        viewModelScope.launch {
            SubscriptionManager.entitlementFlow.collect { ent ->
                _uiState.update {
                    it.copy(
                        entitlement = ent,
                        isPremium = ent.isPremiumActive || it.isAdmin
                    )
                }
            }
        }

        FeatureControlManager.startListening()
        viewModelScope.launch {
            FeatureControlManager.features.collect { features -> _uiState.update { it.copy(appFeatures = features) } }
        }

        recalculatePrayerTimes()
        recalculateQibla()
        startLiveTimer()
        observePrayerTracker()
        observeCompass()
    }

    fun updateFeatureStatus(featureId: String, status: FeatureStatus) {
        FeatureControlManager.publish(featureId, status) { result ->
            result.onFailure { error -> _uiState.update { it.copy(statusMessage = error.message ?: "Could not update feature status") } }
                .onSuccess { _uiState.update { it.copy(statusMessage = "Feature status updated") } }
        }
    }

    private fun checkAndUpdateUserStatus(user: AppUser?) {
        if (user == null) {
            _uiState.update {
                it.copy(
                    currentUser = null,
                    isAdmin = false,
                    isPremium = false
                )
            }
            SubscriptionManager.updateEntitlementForUser("", false, "Free", null)
            return
        }

        // Publish the authenticated Firebase identity immediately so Profile does not
        // temporarily fall back to the signed-out UI while Firestore is loading.
        _uiState.update {
            it.copy(
                currentUser = user,
                isAdmin = user.email.equals(FeatureControlManager.OWNER_EMAIL, ignoreCase = true) && com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.isEmailVerified == true,
                isPremium = user.isPremium
            )
        }

        viewModelScope.launch {
            val serverUser = FirebaseSyncManager.applyServerUserProfile(user)
            val isAdmin = serverUser.email.equals(FeatureControlManager.OWNER_EMAIL, ignoreCase = true) && com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.isEmailVerified == true
            val isPremium = serverUser.isPremium

            SubscriptionManager.updateEntitlementForUser(serverUser.email, isPremium, serverUser.planType, serverUser.expiresAt)

            _uiState.update {
                it.copy(
                    currentUser = serverUser,
                    isAdmin = isAdmin,
                    isPremium = isPremium
                )
            }
        }
    }

    // ==========================================
    // Real Google Sign-In Actions
    // ==========================================

    fun signInWithGoogle(activity: Activity) {
        _uiState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }
        viewModelScope.launch {
            val result = GoogleAuthManager.signInWithGoogleCredentialManager(getApplication(), activity)
            result.onSuccess { user ->
                repository.saveUser(user)
                checkAndUpdateUserStatus(user)
                FirebaseSyncManager.syncUserProfile(user)
                FirebaseSyncManager.pullAndSyncAllData(user.uid, repository)
                _uiState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
                showStatus("Signed in with Google: ${user.displayName}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authErrorMessage = err.message ?: "Authentication failed. Please try again."
                    )
                }
            }
        }
    }

    fun signInWithEmail(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            _uiState.update { it.copy(authErrorMessage = "Please enter a valid email address.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(authErrorMessage = "Password must be at least 6 characters.") }
            return
        }

        _uiState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }
        viewModelScope.launch {
            val result = GoogleAuthManager.signInWithEmailAndPassword(getApplication(), cleanEmail, password)
            result.onSuccess { user ->
                repository.saveUser(user)
                checkAndUpdateUserStatus(user)
                FirebaseSyncManager.syncUserProfile(user)
                FirebaseSyncManager.pullAndSyncAllData(user.uid, repository)
                _uiState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
                showStatus("Welcome back, ${user.displayName}!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authErrorMessage = err.message ?: "Invalid email or password."
                    )
                }
            }
        }
    }

    fun signUpWithEmail(email: String, password: String, displayName: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            _uiState.update { it.copy(authErrorMessage = "Please enter a valid email address.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(authErrorMessage = "Password must be at least 6 characters.") }
            return
        }

        _uiState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }
        viewModelScope.launch {
            val result = GoogleAuthManager.createUserWithEmailAndPassword(getApplication(), cleanEmail, password, displayName)
            result.onSuccess { user ->
                repository.saveUser(user)
                checkAndUpdateUserStatus(user)
                FirebaseSyncManager.syncUserProfile(user)
                FirebaseSyncManager.pullAndSyncAllData(user.uid, repository)
                _uiState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
                showStatus("Account created! Welcome, ${user.displayName}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authErrorMessage = err.message ?: "Failed to create account."
                    )
                }
            }
        }
    }

    fun sendPasswordReset(email: String, onResult: (Boolean, String) -> Unit) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            onResult(false, "Please enter a valid email address.")
            return
        }
        viewModelScope.launch {
            val result = GoogleAuthManager.sendPasswordResetEmail(cleanEmail)
            result.onSuccess {
                onResult(true, "Password reset link sent to $cleanEmail. Please check your inbox.")
            }.onFailure { err ->
                onResult(false, err.message ?: "Failed to send reset email.")
            }
        }
    }

    fun dismissAuthError() {
        _uiState.update { it.copy(authErrorMessage = null) }
    }

    fun signOutUser(context: Context) {
        viewModelScope.launch {
            val uid = _uiState.value.currentUser?.uid.orEmpty()
            // Delete the FCM token while FirebaseAuth still has permission to
            // write to users/{uid}/deviceTokens/{token}; cleanup after sign-out
            // would be rejected by the owner-only Firestore rule.
            val tokenCleanupSucceeded = uid.isBlank() ||
                runCatching { FcmTokenRegistrar.unregisterBeforeSignOut(context, uid) }.isSuccess
            val signOutResult = GoogleAuthManager.signOut(context)
            if (signOutResult.isFailure) {
                // Token cleanup ran before sign-out. If Firebase kept the session
                // alive, restore this device's registration so notifications continue.
                if (uid.isNotBlank()) {
                    com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                        .addOnSuccessListener { token ->
                            FcmTokenRegistrar.register(context, uid, token)
                        }
                }
                showStatus("Sign out failed: ${signOutResult.exceptionOrNull()?.localizedMessage ?: "Please try again."}")
                return@launch
            }
            _uiState.update {
                it.copy(
                    currentUser = null,
                    isAdmin = false,
                    isPremium = false
                )
            }
            SubscriptionManager.updateEntitlementForUser("", false, "Free", null)
            showStatus(
                if (tokenCleanupSucceeded) "Signed out successfully."
                else "Signed out, but push-token cleanup failed. Reconnect, sign in to this account, then sign out again to retry cleanup."
            )
        }
    }


    // ==========================================
    // GPS Device Location
    // ==========================================

    fun fetchDeviceLocation(context: Context) {
        _uiState.update { it.copy(isLocating = true) }
        viewModelScope.launch {
            val result = DeviceLocationProvider.getCurrentDeviceLocation(context)
            _uiState.update { it.copy(isLocating = false) }
            result.onSuccess { location ->
                setCity(location)
                showStatus("GPS Location updated: ${location.name}, ${location.country}")
            }.onFailure { error ->
                showStatus("Location error: ${error.message}")
            }
        }
    }

    // ==========================================
    // Compass Calibration
    // ==========================================

    fun setCompassOffset(offsetDegrees: Float) {
        val safeOffset = offsetDegrees.coerceIn(-180f, 180f)
        compassManager.setCalibrationOffset(safeOffset)
        compassPrefs.edit().putFloat("compass_offset_degrees", safeOffset).apply()
        _uiState.update { it.copy(compassOffsetDegrees = safeOffset) }
        showStatus("Compass calibration offset: ${if (safeOffset >= 0) "+$safeOffset" else "$safeOffset"}°")
    }

    fun resetCompassCalibration() {
        compassManager.setCalibrationOffset(0f)
        compassPrefs.edit().putFloat("compass_offset_degrees", 0f).apply()
        _uiState.update { it.copy(compassOffsetDegrees = 0f) }
        showStatus("Compass calibration reset to 0°")
    }

    // ==========================================
    // Theme Selection
    // ==========================================

    fun setTheme(theme: AppThemeType) {
        ThemeManager.setTheme(theme)
        _uiState.update { it.copy(currentTheme = theme) }
        showStatus("Theme updated to ${theme.title}")
    }

    // ==========================================
    // Quran & Hadith Reading Positions & Notes
    // ==========================================

    fun saveQuranReadingPosition(surahNumber: Int, ayahNumber: Int, surahName: String) {
        viewModelScope.launch {
            val pos = QuranReadingPosition(
                surahNumber = surahNumber,
                ayahNumber = ayahNumber,
                surahName = surahName,
                paraNumber = 1
            )
            repository.saveQuranReadingPosition(pos)
            val uid = _uiState.value.currentUser?.uid ?: ""
            if (uid.isNotBlank()) {
                FirebaseSyncManager.saveQuranPosition(uid, pos)
            }
        }
    }

    fun addQuranNote(surahNumber: Int, ayahNumber: Int, surahName: String, text: String) {
        viewModelScope.launch {
            val note = QuranNote(
                surahNumber = surahNumber,
                ayahNumber = ayahNumber,
                surahName = surahName,
                noteText = text
            )
            repository.addQuranNote(note)
            val uid = _uiState.value.currentUser?.uid ?: ""
            if (uid.isNotBlank()) {
                FirebaseSyncManager.saveQuranNote(uid, note)
            }
            showStatus("Note saved for Surah $surahName Ayah $ayahNumber")
        }
    }

    fun saveHadithReadingPosition(bookId: String, chapterName: String, hadithId: Int, hadithNumber: String) {
        viewModelScope.launch {
            val pos = HadithReadingPosition(
                bookId = bookId,
                chapterName = chapterName,
                hadithId = hadithId,
                hadithNumber = hadithNumber
            )
            repository.saveHadithReadingPosition(pos)
            val uid = _uiState.value.currentUser?.uid ?: ""
            if (uid.isNotBlank()) {
                FirebaseSyncManager.saveHadithPosition(uid, pos)
            }
        }
    }

    fun addHadithNote(bookId: String, hadithId: Int, text: String) {
        viewModelScope.launch {
            val note = HadithNote(
                bookId = bookId,
                hadithId = hadithId,
                noteText = text
            )
            repository.addHadithNote(note)
            val uid = _uiState.value.currentUser?.uid ?: ""
            if (uid.isNotBlank()) {
                FirebaseSyncManager.saveHadithNote(uid, note)
            }
            showStatus("Note saved for Hadith #$hadithId")
        }
    }

    fun updateKhatamPages(completed: Int) {
        viewModelScope.launch {
            val current = _uiState.value.khatamProgress ?: KhatamProgress()
            val updated = current.copy(
                completedPages = completed.coerceIn(0, 604),
                isCompleted = completed >= 604,
                lastUpdated = System.currentTimeMillis()
            )
            repository.saveKhatamProgress(updated)
            showStatus("Khatam progress updated: $completed / 604 pages")
        }
    }

    // ==========================================
    // Subscription & Paywall
    // ==========================================

    fun showPaywall(featureName: String = "Muslim Ummah Premium") {
        _uiState.update {
            it.copy(
                showPaywallModal = true,
                paywallTriggerFeature = featureName
            )
        }
    }

    fun dismissPaywall() {
        _uiState.update { it.copy(showPaywallModal = false) }
    }

    fun launchSubscriptionPurchase(activity: android.app.Activity, planId: String) {
        val user = _uiState.value.currentUser
        if (user == null) {
            showStatus("Please sign in before subscribing.")
            return
        }
        val plan = com.example.data.subscription.SubscriptionPricingManager.plansState.value.find { it.id == planId }
        val googlePlayId = plan?.googlePlayProductId
        if (googlePlayId.isNullOrBlank()) {
            showStatus("This subscription product is not configured in Google Play yet.")
            return
        }

        com.example.data.subscription.PlayBillingManager.launchPurchaseFlow(activity, googlePlayId) { success, errorMsg ->
            if (!success && errorMsg != null) {
                showStatus(errorMsg)
            }
        }
    }

    fun subscribePlan(planId: String) {
        // Fallback for non-activity calls
        val plan = com.example.data.subscription.SubscriptionPricingManager.plansState.value.find { it.id == planId }
        showStatus("To subscribe to ${plan?.name ?: planId}, complete checkout via Google Play.")
    }

    fun restorePurchases() {
        com.example.data.subscription.PlayBillingManager.restorePurchases { count, message ->
            showStatus(message)
        }
    }

    fun triggerManualCloudSync() {
        val user = _uiState.value.currentUser
        if (user == null) {
            showStatus("Please sign in to sync with cloud.")
            return
        }
        viewModelScope.launch {
            showStatus("Syncing data with cloud...")
            try {
                FirebaseSyncManager.syncUserProfile(user)
                FirebaseSyncManager.pullAndSyncAllData(user.uid, repository)
                showStatus("Cloud sync complete! Alhamdulillah.")
            } catch (e: Exception) {
                showStatus("Sync finished locally.")
            }
        }
    }

    // ==========================================
    // Admin User & Subscription Management
    // ==========================================

    fun setAdminUserSearch(query: String) {
        _uiState.update { it.copy(adminUserSearchQuery = query) }
    }

    fun setAdminFilterPlan(plan: String) {
        _uiState.update { it.copy(adminFilterPlan = plan) }
    }

    fun updateUserSubscription(email: String, isPremium: Boolean, planType: String, durationDays: Int? = null) {
        viewModelScope.launch {
            val expiresAt = if (durationDays != null) {
                System.currentTimeMillis() + (durationDays.toLong() * 24 * 3600 * 1000)
            } else null

            repository.updateSubscription(email, isPremium, planType, expiresAt)

            if (_uiState.value.currentUser?.email.equals(email, ignoreCase = true)) {
                val updated = repository.getUserByEmail(email)
                checkAndUpdateUserStatus(updated)
            }
            showStatus("Updated subscription for $email -> $planType")
        }
    }

    fun deleteUserByAdmin(email: String) {
        viewModelScope.launch {
            repository.deleteUser(email)
            showStatus("User $email has been removed.")
        }
    }

    fun addNewUserByAdmin(email: String, displayName: String, isPremium: Boolean, planType: String) {
        viewModelScope.launch {
            val existing = repository.getUserByEmail(email)
            if (existing != null) {
                showStatus("User with email $email already exists.")
                return@launch
            }
            val newUser = AppUser(
                email = email.trim(),
                displayName = displayName.ifBlank { email.substringBefore("@") },
                isPremium = isPremium,
                planType = planType,
                role = "USER",
                registeredDate = System.currentTimeMillis()
            )
            repository.saveUser(newUser)
            showStatus("Created user $email successfully.")
        }
    }

    // ==========================================
    // Qada Prayers & Fasting Tracker (Premium)
    // ==========================================

    fun incrementQada(prayerName: String) {
        _uiState.update {
            when (prayerName.lowercase(Locale.US)) {
                "fajr" -> it.copy(qadaFajr = it.qadaFajr + 1)
                "dhuhr" -> it.copy(qadaDhuhr = it.qadaDhuhr + 1)
                "asr" -> it.copy(qadaAsr = it.qadaAsr + 1)
                "maghrib" -> it.copy(qadaMaghrib = it.qadaMaghrib + 1)
                "isha" -> it.copy(qadaIsha = it.qadaIsha + 1)
                "fasts" -> it.copy(qadaFasts = it.qadaFasts + 1)
                else -> it
            }
        }
    }

    fun decrementQada(prayerName: String) {
        _uiState.update {
            when (prayerName.lowercase(Locale.US)) {
                "fajr" -> it.copy(qadaFajr = (it.qadaFajr - 1).coerceAtLeast(0))
                "dhuhr" -> it.copy(qadaDhuhr = (it.qadaDhuhr - 1).coerceAtLeast(0))
                "asr" -> it.copy(qadaAsr = (it.qadaAsr - 1).coerceAtLeast(0))
                "maghrib" -> it.copy(qadaMaghrib = (it.qadaMaghrib - 1).coerceAtLeast(0))
                "isha" -> it.copy(qadaIsha = (it.qadaIsha - 1).coerceAtLeast(0))
                "fasts" -> it.copy(qadaFasts = (it.qadaFasts - 1).coerceAtLeast(0))
                else -> it
            }
        }
    }

    fun setReciter(reciter: String) {
        _uiState.update { it.copy(selectedReciter = reciter) }
        showStatus("Quran reciter set to $reciter")
    }

    fun setAdhanSound(adhan: String) {
        _uiState.update { it.copy(selectedAdhanSound = adhan) }
        showStatus("Adhan sound set to $adhan")
    }

    fun showStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
        viewModelScope.launch {
            delay(3500L)
            _uiState.update { if (it.statusMessage == msg) it.copy(statusMessage = null) else it }
        }
    }

    // ==========================================
    // Existing Prayer, Qibla, Tasbih logic
    // ==========================================

    private fun observePrayerTracker() {
        val city = _uiState.value.selectedCity
        val offsetMinutes = (city.timezoneOffsetHours * 60.0).toInt()
        val sign = if (offsetMinutes >= 0) "+" else "-"
        val absoluteOffset = kotlin.math.abs(offsetMinutes)
        val trackerTimeZone = city.timezoneId?.takeIf { it.isNotBlank() }
            ?.let { java.util.TimeZone.getTimeZone(it) }
            ?: java.util.TimeZone.getTimeZone(
                String.format(Locale.US, "GMT%s%02d:%02d", sign, absoluteOffset / 60, absoluteOffset % 60)
            )
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = trackerTimeZone
        }.format(Date())
        if (lastObservedPrayerTrackerDateKey == todayKey) return
        lastObservedPrayerTrackerDateKey = todayKey
        // Only the currently selected city's day may update the visible tracker.
        // Cancel the previous Room flow when the selected timezone crosses midnight
        // or the user switches to a city on a different local date.
        prayerTrackerJob?.cancel()
        prayerTrackerJob = viewModelScope.launch {
            repository.getPrayerTracker(todayKey).collect { record ->
                if (record != null) {
                    _uiState.update { it.copy(prayerTracker = record) }
                } else {
                    val newRecord = PrayerTrackerRecord(dateKey = todayKey)
                    _uiState.update { it.copy(prayerTracker = newRecord) }
                }
            }
        }
    }

    private fun observeCompass() {
        compassManager.startListening()
        viewModelScope.launch {
            compassManager.azimuthFlow.collect { azimuth ->
                val qibla = _uiState.value.qiblaDirection
                var diff = abs(azimuth - qibla.toFloat())
                if (diff > 180f) diff = 360f - diff
                // Never report alignment from the initial zero-degree placeholder
                // when the device has no usable compass sensor.
                val aligned = _uiState.value.isSensorAvailable && diff <= 4.0f

                if (aligned && !_uiState.value.isQiblaAligned) {
                    vibrateGentle()
                }

                _uiState.update {
                    it.copy(
                        compassAzimuth = azimuth,
                        isQiblaAligned = aligned
                    )
                }
            }
        }
        viewModelScope.launch {
            compassManager.isSensorAvailable.collect { available ->
                _uiState.update {
                    it.copy(
                        isSensorAvailable = available,
                        isQiblaAligned = if (available) it.isQiblaAligned else false
                    )
                }
            }
        }
        viewModelScope.launch {
            compassManager.accuracyFlow.collect { accuracy ->
                _uiState.update { it.copy(compassAccuracy = accuracy) }
            }
        }
    }

    private fun startLiveTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                recalculatePrayerTimes()
            }
        }
    }

    fun setCity(city: CityLocation) {
        // Persist the selected/GPS city so reboot and timezone rescheduling use the same location.
        getApplication<Application>().getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            .edit()
            .putString("city_name", city.name)
            .putString("city_country", city.country)
            .putFloat("city_latitude", city.latitude.toFloat())
            .putFloat("city_longitude", city.longitude.toFloat())
            .putFloat("city_timezone_offset", city.timezoneOffsetHours.toFloat())
            .putString("city_timezone_id", city.timezoneId)
            .apply()
        _uiState.update { it.copy(selectedCity = city) }
        recalculatePrayerTimes()
        recalculateQibla()
    }

    fun setCalculationMethod(method: CalculationMethod) {
        getApplication<Application>().getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            .edit().putString("calculation_method", method.name).apply()
        _uiState.update { it.copy(calculationMethod = method) }
        recalculatePrayerTimes()
    }

    fun setJuristicMethod(method: JuristicMethod) {
        getApplication<Application>().getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            .edit().putString("juristic_method", method.name).apply()
        _uiState.update { it.copy(juristicMethod = method) }
        recalculatePrayerTimes()
    }

    fun setPrayerNotificationsEnabled(enabled: Boolean) {
        getApplication<Application>().getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            .edit().putBoolean("prayer_notifications_enabled", enabled).apply()
        lastAlarmScheduleFingerprint = null
        recalculatePrayerTimes()
    }

    fun setDailyReminderPreferences(quranEnabled: Boolean, hadithEnabled: Boolean, duaEnabled: Boolean) {
        val app = getApplication<Application>()
        app.getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE).edit()
            .putBoolean("daily_quran_reminder_enabled", false)
            .putBoolean("daily_hadith_reminder_enabled", hadithEnabled)
            .putBoolean("daily_dua_reminder_enabled", duaEnabled)
            .apply()
        com.example.ui.util.PrayerNotificationManager.scheduleDailyReminders(app, false, hadithEnabled, duaEnabled)
        lastAlarmScheduleFingerprint = null
    }

    fun setTahajjudReminderEnabled(enabled: Boolean) {
        getApplication<Application>().getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            .edit().putBoolean("tahajjud_reminder_enabled", enabled).apply()
        lastAlarmScheduleFingerprint = null
        recalculatePrayerTimes()
    }

    private fun recalculatePrayerTimes() {
        val city = _uiState.value.selectedCity
        // Derive the calendar date in the selected city's clock, not the phone's
        // timezone. This matters around midnight when the selected city is abroad.
        val offsetMinutes = (city.timezoneOffsetHours * 60.0).toInt()
        val sign = if (offsetMinutes >= 0) "+" else "-"
        val absoluteOffset = kotlin.math.abs(offsetMinutes)
        val fixedOffsetZone = String.format(
            Locale.US, "GMT%s%02d:%02d", sign, absoluteOffset / 60, absoluteOffset % 60
        )
        val cityTimeZone = city.timezoneId
            ?.takeIf { it.isNotBlank() }
            ?.let { java.util.TimeZone.getTimeZone(it) }
            ?: java.util.TimeZone.getTimeZone(fixedOffsetZone)
        val cityCalendar = Calendar.getInstance(cityTimeZone)
        val prayerDayNoon = (cityCalendar.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val effectiveOffsetHours = cityTimeZone.getOffset(prayerDayNoon.timeInMillis).toDouble() /
            (1000.0 * 60.0 * 60.0)
        val cityDateKey = String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cityCalendar.get(Calendar.YEAR),
            cityCalendar.get(Calendar.MONTH) + 1,
            cityCalendar.get(Calendar.DAY_OF_MONTH)
        )
        val times = PrayerCalculator.calculateTimes(
            calendar = cityCalendar,
            latitude = city.latitude,
            longitude = city.longitude,
            timezoneOffsetHours = effectiveOffsetHours,
            method = _uiState.value.calculationMethod,
            juristic = _uiState.value.juristicMethod,
            timezoneId = cityTimeZone.id
        )
        _uiState.update {
            it.copy(
                prayerTimes = times,
                currentHijriDate = HijriCalendarHelper.getHijriDate(cityCalendar)
            )
        }
        // The prayer tracker must roll over at local midnight while the app stays open.
        observePrayerTracker()
        try {
            val app = getApplication<Application>()
            val prefs = app.getSharedPreferences("muslim_ummah_prayer", Context.MODE_PRIVATE)
            val prayerEnabled = prefs.getBoolean("prayer_notifications_enabled", true)
            val quranEnabled = false
            prefs.edit().putBoolean("daily_quran_reminder_enabled", false).apply()
            val hadithEnabled = prefs.getBoolean("daily_hadith_reminder_enabled", true)
            val duaEnabled = prefs.getBoolean("daily_dua_reminder_enabled", true)
            val tahajjudEnabled = prefs.getBoolean("tahajjud_reminder_enabled", false)
            val fingerprint = listOf(
                cityDateKey, city.name, city.latitude, city.longitude, cityTimeZone.id, effectiveOffsetHours,
                _uiState.value.calculationMethod.name, _uiState.value.juristicMethod.name,
                prayerEnabled, quranEnabled, hadithEnabled, duaEnabled, tahajjudEnabled
            ).joinToString("|")
            if (fingerprint != lastAlarmScheduleFingerprint) {
                com.example.ui.util.PrayerNotificationManager.schedulePrayerNotifications(app, times, prayerEnabled)
                com.example.ui.util.PrayerNotificationManager.scheduleDailyReminders(app, quranEnabled, hadithEnabled, duaEnabled)
                com.example.ui.util.PrayerNotificationManager.scheduleTahajjudReminder(
                    app, times.fajr.timeMillis, tahajjudEnabled,
                    city.latitude, city.longitude, city.timezoneOffsetHours, cityTimeZone.id
                )
                lastAlarmScheduleFingerprint = fingerprint
            }
        } catch (e: Throwable) {
            // Gracefully ignore during unit tests / headless environments
        }
    }

    private fun recalculateQibla() {
        val city = _uiState.value.selectedCity
        compassManager.setLocation(city.latitude, city.longitude)
        val direction = QiblaCalculator.calculateQiblaDirection(city.latitude, city.longitude)
        val distance = QiblaCalculator.calculateDistanceToKaabaKm(city.latitude, city.longitude)
        _uiState.update {
            it.copy(
                qiblaDirection = direction,
                distanceToKaabaKm = distance
            )
        }
    }

    fun togglePrayer(prayerName: String) {
        val current = _uiState.value.prayerTracker
        val updated = when (prayerName.lowercase(Locale.US)) {
            "fajr" -> current.copy(fajrDone = !current.fajrDone)
            "dhuhr" -> current.copy(dhuhrDone = !current.dhuhrDone)
            "asr" -> current.copy(asrDone = !current.asrDone)
            "maghrib" -> current.copy(maghribDone = !current.maghribDone)
            "isha" -> current.copy(ishaDone = !current.ishaDone)
            else -> current
        }
        viewModelScope.launch {
            repository.savePrayerTracker(updated)
            _uiState.update { it.copy(prayerTracker = updated) }
        }
    }

    // Tasbih Actions
    fun incrementTasbih() {
        val state = _uiState.value
        val currentCount = state.tasbihCount + 1
        val target = state.tasbihTarget
        var laps = state.tasbihLaps

        if (state.tasbihVibrationEnabled) vibrateGentle()

        if (currentCount >= target) {
            laps += 1
            vibrateGoalReached()
            _uiState.update { it.copy(tasbihCount = 0, tasbihLaps = laps) }
            saveTasbihHistorySnapshot(state.currentDhikrIndex, target, target, laps)
        } else {
            _uiState.update { it.copy(tasbihCount = currentCount) }
        }
        persistTasbihSession()
    }

    fun resetTasbih() {
        val state = _uiState.value
        if (state.tasbihCount > 0) {
            saveTasbihHistorySnapshot(
                state.currentDhikrIndex,
                state.tasbihCount,
                state.tasbihTarget,
                state.tasbihLaps
            )
        }
        _uiState.update { it.copy(tasbihCount = 0, tasbihLaps = 0) }
        persistTasbihSession()
    }

    fun selectDhikr(index: Int) {
        val preset = TasbihData.PRESETS.getOrNull(index) ?: return
        val state = _uiState.value
        if (state.tasbihCount > 0) {
            saveTasbihHistorySnapshot(
                state.currentDhikrIndex,
                state.tasbihCount,
                state.tasbihTarget,
                state.tasbihLaps
            )
        }
        _uiState.update {
            it.copy(
                currentDhikrIndex = index,
                tasbihTarget = preset.defaultTarget,
                tasbihCount = 0,
                tasbihLaps = 0
            )
        }
        persistTasbihSession()
    }

    fun setTasbihTarget(target: Int) {
        _uiState.update { it.copy(tasbihTarget = target.coerceAtLeast(1)) }
        persistTasbihSession()
    }

    fun toggleTasbihVibration() {
        _uiState.update { it.copy(tasbihVibrationEnabled = !it.tasbihVibrationEnabled) }
        persistTasbihSession()
    }

    private fun persistTasbihSession() {
        val state = _uiState.value
        tasbihPrefs.edit()
            .putInt("current_dhikr_index", state.currentDhikrIndex)
            .putInt("count", state.tasbihCount)
            .putInt("target", state.tasbihTarget)
            .putInt("laps", state.tasbihLaps)
            .putBoolean("vibration_enabled", state.tasbihVibrationEnabled)
            .apply()
    }

    private fun saveTasbihHistorySnapshot(
        dhikrIndex: Int,
        count: Int,
        target: Int,
        laps: Int
    ) {
        val preset = TasbihData.PRESETS.getOrNull(dhikrIndex) ?: return
        viewModelScope.launch {
            repository.saveTasbih(
                TasbihRecord(
                    dhikrText = preset.title,
                    arabicText = preset.arabic,
                    count = count,
                    target = target,
                    laps = laps
                )
            )
        }
    }

    // Quran Actions
    fun setQuranSearch(query: String) {
        _uiState.update { it.copy(quranSearchQuery = query) }
    }

    fun selectSurah(surahNumber: Int) {
        _uiState.update { it.copy(selectedSurahNumber = surahNumber) }
    }

    fun playSurahAudio(surahNumber: Int) {
        val surah = QuranRepository.ALL_SURAHS.find { it.number == surahNumber } ?: return
        val reciter = QuranReciter.ALL_RECITERS.find { it.name == _uiState.value.selectedReciter } ?: QuranReciter.ALL_RECITERS[0]
        audioPlayer.play(surah.number, "Surah ${surah.nameEnglish} (${reciter.name})", surah.getAudioUrl(reciter.id))
    }

    fun playNextSurah() {
        val current = audioPlayer.playbackState.value.currentSurahNumber ?: _uiState.value.selectedSurahNumber ?: 1
        val next = if (current >= 114) 1 else current + 1
        playSurahAudio(next)
    }

    fun playPreviousSurah() {
        val current = audioPlayer.playbackState.value.currentSurahNumber ?: _uiState.value.selectedSurahNumber ?: 1
        val prev = if (current <= 1) 114 else current - 1
        playSurahAudio(prev)
    }

    fun seekAudio(positionMs: Long) {
        audioPlayer.seekTo(positionMs)
    }

    fun setAudioRepeat(count: Int) {
        audioPlayer.setRepeatCount(count)
    }

    // Duas Actions
    fun setDuaCategory(category: String) {
        _uiState.update { it.copy(duaCategory = category) }
    }

    fun setDuaSearch(query: String) {
        _uiState.update { it.copy(duaSearchQuery = query) }
    }

    // Bookmarks
    fun toggleBookmark(type: String, refId: Int, secId: Int = 0, title: String, subtitle: String) {
        viewModelScope.launch {
            val isBookmarked = bookmarks.value.any { it.type == type && it.referenceId == refId && it.secondaryId == secId }
            repository.toggleBookmark(type, refId, secId, title, subtitle, isBookmarked)
            val uid = _uiState.value.currentUser?.uid ?: ""
            if (uid.isNotBlank()) {
                if (isBookmarked) {
                    FirebaseSyncManager.deleteBookmark(uid, type, refId, secId)
                } else {
                    FirebaseSyncManager.saveBookmark(
                        uid,
                        Bookmark(type = type, referenceId = refId, secondaryId = secId, title = title, subtitle = subtitle)
                    )
                }
            }
        }
    }

    fun isItemBookmarked(type: String, refId: Int, secId: Int = 0): Boolean {
        return bookmarks.value.any { it.type == type && it.referenceId == refId && it.secondaryId == secId }
    }

    private fun vibrateGentle() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(35)
            }
        } catch (_: Exception) {}
    }

    private fun vibrateGoalReached() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 100, 80, 150), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(200)
            }
        } catch (_: Exception) {}
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        compassManager.stopListening()
        audioPlayer.release()
    }
}
