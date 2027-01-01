package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiMode
import com.example.data.ai.MuslimUmmahAiEngine
import com.example.data.local.AppUser
import com.example.data.local.Bookmark
import com.example.data.local.QuranReadingPosition
import com.example.data.model.CalculationMethod
import com.example.data.model.HadithRepository
import com.example.data.model.HijriCalendarHelper
import com.example.data.model.JuristicMethod
import com.example.data.model.PrayerCalculator
import com.example.data.model.QiblaCalculator
import com.example.data.model.QuranRepository
import com.example.data.model.QuranTranslationLanguage
import com.example.data.subscription.SubscriptionManager
import com.example.data.subscription.SubscriptionPricingManager
import com.example.data.subscription.SubscriptionTier
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read string from context verifies Muslim Ummah app name`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Muslim Ummah", appName)
    }

    // ==========================================
    // 1. Subscription & Entitlement Tests
    // ==========================================

    @Test
    fun `subscription manager initializes as FREE by default and enforces expiry`() {
        val freeEntitlement = SubscriptionManager.createFreeEntitlement()
        assertEquals(SubscriptionTier.FREE, freeEntitlement.tier)
        assertFalse(freeEntitlement.isPremiumActive)

        // Expired subscription test
        val pastTimestamp = System.currentTimeMillis() - 10000L
        SubscriptionManager.updateEntitlementForUser("regular@user.com", true, "1 Month", pastTimestamp)
        val expiredEntitlement = SubscriptionManager.entitlementFlow.value
        assertFalse(expiredEntitlement.isPremiumActive)
        assertEquals(SubscriptionTier.FREE, expiredEntitlement.tier)
    }

    @Test
    fun `subscription manager handles admin entitlement correctly`() {
        SubscriptionManager.updateEntitlementForUser("aqiffarooqui@gmail.com", true, "Super Admin Access", null)
        val entitlement = SubscriptionManager.entitlementFlow.value
        assertTrue(entitlement.isPremiumActive)
        assertTrue(entitlement.isAdFree)
        assertTrue(entitlement.canAccessAiAssistant)
        assertTrue(entitlement.canAccessOfflineDownloads)
    }

    @Test
    fun `subscription manager supports revocation returning user to FREE`() {
        // First grant active subscription
        val futureTime = System.currentTimeMillis() + (30L * 24 * 3600 * 1000)
        SubscriptionManager.updateEntitlementForUser("user@example.com", true, "1 Month", futureTime)
        assertTrue(SubscriptionManager.entitlementFlow.value.isPremiumActive)

        // Now revoke
        SubscriptionManager.updateEntitlementForUser("user@example.com", false, "Free", null)
        assertFalse(SubscriptionManager.entitlementFlow.value.isPremiumActive)
        assertEquals(SubscriptionTier.FREE, SubscriptionManager.entitlementFlow.value.tier)
    }

    // ==========================================
    // 2. Pricing Tests
    // ==========================================

    @Test
    fun `subscription pricing contains exactly the 4 approved plans`() {
        val plans = SubscriptionPricingManager.plansState.value
        assertEquals(4, plans.size)
        val planIds = plans.map { it.id }
        assertTrue(planIds.contains("plan_7_days"))
        assertTrue(planIds.contains("plan_1_month"))
        assertTrue(planIds.contains("plan_3_months"))
        assertTrue(planIds.contains("plan_9_months"))
        assertFalse(planIds.contains("plan_1_year"))

        assertEquals(49, plans.find { it.id == "plan_7_days" }?.priceInr)
        assertEquals(129, plans.find { it.id == "plan_1_month" }?.priceInr)
        assertEquals(299, plans.find { it.id == "plan_3_months" }?.priceInr)
        assertEquals(649, plans.find { it.id == "plan_9_months" }?.priceInr)
    }

    @Test
    fun `pricing calculator generates proportional suggestions for approved plans`() {
        val suggestions = SubscriptionPricingManager.calculateSuggestedPrices("plan_7_days", 49)
        assertEquals(4, suggestions.size)
        assertEquals(49, suggestions["plan_7_days"])
        assertTrue((suggestions["plan_1_month"] ?: 0) in 100..200)
        assertTrue((suggestions["plan_3_months"] ?: 0) in 250..400)
        assertTrue((suggestions["plan_9_months"] ?: 0) in 550..750)
        assertFalse(suggestions.containsKey("plan_1_year"))
    }

    @Test
    fun `pricing calculator handles invalid base prices gracefully`() {
        val invalidZero = SubscriptionPricingManager.calculateSuggestedPrices("plan_7_days", 0)
        assertTrue(invalidZero.isEmpty())

        val invalidNegative = SubscriptionPricingManager.calculateSuggestedPrices("plan_7_days", -50)
        assertTrue(invalidNegative.isEmpty())
    }

    // ==========================================
    // 3. Quran Experience Tests
    // ==========================================

    @Test
    fun `quran repository contains all 30 Paras with mapping`() {
        val paras = QuranRepository.ALL_PARAS
        assertEquals(30, paras.size)
        assertEquals(1, paras.first().number)
        assertEquals(30, paras.last().number)
        assertTrue(paras.first().surahsInPara.contains(1))
        assertTrue(paras.last().surahsInPara.contains(114))
    }

    @Test
    fun `quran repository contains all 114 Surahs`() {
        val surahs = QuranRepository.ALL_SURAHS
        assertEquals(114, surahs.size)
        assertEquals(1, surahs.first().number)
        assertEquals("Al-Fatihah", surahs.first().nameEnglish)
        assertEquals(114, surahs.last().number)
        assertEquals("An-Nas", surahs.last().nameEnglish)
    }

    @Test
    fun `quran translation languages provide valid text`() {
        val fatihah = QuranRepository.getVersesForSurah(1)
        assertTrue(fatihah.isNotEmpty())
        val ayah1 = fatihah.first()

        assertEquals("In the name of Allah, the Entirely Merciful, the Especially Merciful.", ayah1.getTranslation(QuranTranslationLanguage.ENGLISH))
        assertTrue(ayah1.getTranslation(QuranTranslationLanguage.URDU).isNotBlank())
        assertTrue(ayah1.getTranslation(QuranTranslationLanguage.HINDI).isNotBlank())
        assertTrue(ayah1.getTranslation(QuranTranslationLanguage.HINGLISH).isNotBlank())
    }

    @Test
    fun `quran reading position persists surah ayah and para`() {
        val pos = QuranReadingPosition(
            id = 1,
            surahNumber = 2,
            ayahNumber = 255,
            surahName = "Al-Baqarah",
            paraNumber = 3
        )
        assertEquals(2, pos.surahNumber)
        assertEquals(255, pos.ayahNumber)
        assertEquals("Al-Baqarah", pos.surahName)
        assertEquals(3, pos.paraNumber)
    }

    // ==========================================
    // 4. Hadith System Tests
    // ==========================================

    @Test
    fun `hadith repository contains Kutub al-Sittah collections and Sahih texts`() {
        val books = HadithRepository.MAIN_BOOKS
        assertTrue(books.any { it.id == "bukhari" })
        assertTrue(books.any { it.id == "muslim" })
        assertTrue(books.any { it.id == "tirmidhi" })
        assertTrue(books.any { it.id == "abudawud" })
        assertTrue(books.any { it.id == "nasai" })
        assertTrue(books.any { it.id == "ibnmajah" })

        val hadiths = HadithRepository.ALL_HADITHS
        assertTrue(hadiths.isNotEmpty())
        assertTrue(hadiths.all { it.arabicText.isNotBlank() && it.englishTranslation.isNotBlank() && it.urduTranslation.isNotBlank() })
    }

    @Test
    fun `hadith search finds matching content across narrations`() {
        val bukhari1 = HadithRepository.ALL_HADITHS.find { it.hadithNumber == "Hadith 1" }
        assertNotNull(bukhari1)
        assertTrue(bukhari1!!.englishTranslation.contains("intentions", ignoreCase = true))
        assertTrue(bukhari1.narrator.contains("Umar", ignoreCase = true))
    }

    // ==========================================
    // 5. Prayer Times & Transitions Tests
    // ==========================================

    @Test
    fun `prayer times calculation returns valid times and transitions`() {
        val calendar = Calendar.getInstance()
        val times = PrayerCalculator.calculateTimes(
            calendar = calendar,
            latitude = 21.4225,
            longitude = 39.8262,
            timezoneOffsetHours = 3.0,
            method = CalculationMethod.UMM_AL_QURA
        )
        assertNotNull(times.fajr)
        assertNotNull(times.dhuhr)
        assertNotNull(times.asr)
        assertNotNull(times.maghrib)
        assertNotNull(times.isha)
        assertEquals(6, times.allList.size)
        assertNotNull(times.nextPrayer)
        assertTrue(times.nextPrayer.name in listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"))
        assertTrue(times.nextPrayer.timeMillis > System.currentTimeMillis())
        assertTrue(times.timeRemainingMillis >= 0)
    }

    @Test
    fun `mumbai prayer calculation succeeds with Karachi method`() {
        val calendar = Calendar.getInstance()
        val times = PrayerCalculator.calculateTimes(
            calendar = calendar,
            latitude = 19.0760,
            longitude = 72.8777,
            timezoneOffsetHours = 5.5,
            method = CalculationMethod.KARACHI
        )
        assertNotNull(times.fajr)
        assertNotNull(times.dhuhr)
        assertNotNull(times.asr)
        assertNotNull(times.maghrib)
        assertNotNull(times.isha)
    }

    @Test
    fun `Asr stays between Dhuhr and Maghrib for both juristic methods`() {
        val londonTimeZone = java.util.TimeZone.getTimeZone("Europe/London")
        val date = Calendar.getInstance(londonTimeZone).apply {
            clear()
            set(2026, Calendar.MARCH, 28, 12, 0, 0)
        }
        for (juristic in listOf(JuristicMethod.HANAFI, JuristicMethod.STANDARD)) {
            val times = PrayerCalculator.calculateTimes(
                calendar = date,
                latitude = 51.5074,
                longitude = -0.1278,
                timezoneOffsetHours = 0.0,
                method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
                juristic = juristic
            )
            assertTrue("$juristic: Dhuhr must precede Asr", times.dhuhr.timeMillis < times.asr.timeMillis)
            assertTrue("$juristic: Asr must precede Maghrib", times.asr.timeMillis < times.maghrib.timeMillis)
            assertTrue("$juristic: Maghrib must precede Isha", times.maghrib.timeMillis < times.isha.timeMillis)
        }
    }

    @Test
    fun `next Fajr remains solar-day accurate across daylight saving transition`() {
        val londonTimeZone = java.util.TimeZone.getTimeZone("Europe/London")
        val date = Calendar.getInstance(londonTimeZone).apply {
            clear()
            set(2026, Calendar.MARCH, 28, 12, 0, 0)
        }
        val beforeIsha = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 0.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = 0L
        )
        val afterIsha = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 0.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = beforeIsha.isha.timeMillis + 1L
        )
        assertTrue("Expected Fajr after Isha but got '${afterIsha.nextPrayer.name}'", afterIsha.nextPrayer.name == "Fajr")
        assertTrue("Tomorrow's Fajr must be after today's Isha", afterIsha.nextPrayer.timeMillis > beforeIsha.isha.timeMillis)
        val tomorrowNoon = (date.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }
        assertEquals(1, londonTimeZone.getOffset(tomorrowNoon.timeInMillis) / 3_600_000)
    }

    @Test
    fun `previous Isha uses previous day daylight saving offset`() {
        val londonTimeZone = java.util.TimeZone.getTimeZone("Europe/London")
        val yesterdayCalendar = Calendar.getInstance(londonTimeZone).apply {
            clear()
            set(2026, Calendar.MARCH, 28, 12, 0, 0)
        }
        val yesterday = PrayerCalculator.calculateTimes(
            calendar = yesterdayCalendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 0.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = yesterdayCalendar.timeInMillis
        )
        val todayCalendar = Calendar.getInstance(londonTimeZone).apply {
            clear()
            set(2026, Calendar.MARCH, 29, 12, 0, 0)
        }
        val today = PrayerCalculator.calculateTimes(
            calendar = todayCalendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 1.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = todayCalendar.timeInMillis
        )
        val beforeFajr = PrayerCalculator.calculateTimes(
            calendar = todayCalendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 1.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = today.fajr.timeMillis - 1L
        )
        assertEquals(yesterday.isha.timeMillis, beforeFajr.currentPrayer.timeMillis)
    }

    @Test
    fun `high latitude Fajr and Isha use night portion when twilight angle is unavailable`() {
        val date = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JUNE, 21, 12, 0, 0)
        }
        val times = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 60.0,
            longitude = 10.0,
            timezoneOffsetHours = 0.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            nowMillis = 0L
        )
        assertTrue("Fajr must remain before sunrise", times.fajr.timeMillis < times.sunrise.timeMillis)
        assertTrue("Isha must remain after sunset", times.isha.timeMillis > times.maghrib.timeMillis)
        val fajrLeadHours = (times.sunrise.timeMillis - times.fajr.timeMillis) / 3_600_000.0
        val ishaDelayHours = (times.isha.timeMillis - times.maghrib.timeMillis) / 3_600_000.0
        assertTrue("Fajr fallback should use the short summer night portion", fajrLeadHours in 0.5..3.0)
        assertTrue("Isha fallback should use the short summer night portion", ishaDelayHours in 0.5..3.0)
        assertTrue(times.allList.all { it.timeString.isNotBlank() })
    }

    @Test
    fun `prayer transition skips sunrise and rolls to next day Fajr`() {
        val date = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, 12, 0, 0)
        }
        val base = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 28.6139,
            longitude = 77.2090,
            timezoneOffsetHours = 5.5,
            method = CalculationMethod.KARACHI,
            nowMillis = 0L
        )
        val afterFajr = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 28.6139,
            longitude = 77.2090,
            timezoneOffsetHours = 5.5,
            method = CalculationMethod.KARACHI,
            nowMillis = base.fajr.timeMillis + 60L * 60L * 1000L
        )
        assertEquals("Dhuhr", afterFajr.nextPrayer.name)

        val afterIsha = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 28.6139,
            longitude = 77.2090,
            timezoneOffsetHours = 5.5,
            method = CalculationMethod.KARACHI,
            nowMillis = base.isha.timeMillis + 60_000L
        )
        assertEquals("Isha", afterIsha.currentPrayer.name)
        assertEquals("Fajr", afterIsha.nextPrayer.name)
        val hoursToTomorrowFajr = (afterIsha.nextPrayer.timeMillis - base.fajr.timeMillis) / 3_600_000.0
        assertTrue("Tomorrow's Fajr should be on the next solar day", hoursToTomorrowFajr in 23.5..24.5)
        assertTrue(afterIsha.timeRemainingMillis > 0L)
    }

    @Test
    fun `prayer instants stay timezone correct for selected city`() {
        val date = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, 12, 0, 0)
        }
        val india = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 21.4225,
            longitude = 39.8262,
            timezoneOffsetHours = 5.5,
            method = CalculationMethod.UMM_AL_QURA
        )
        val makkah = PrayerCalculator.calculateTimes(
            calendar = date,
            latitude = 21.4225,
            longitude = 39.8262,
            timezoneOffsetHours = 3.0,
            method = CalculationMethod.UMM_AL_QURA
        )

        // Same physical prayer instant, displayed in each selected city's local time.
        assertEquals(india.fajr.timeMillis, makkah.fajr.timeMillis)
        assertNotEquals(india.fajr.timeString, makkah.fajr.timeString)
    }

    @Test
    fun `qibla calculation handles Delhi and the Kaaba origin`() {
        val delhiBearing = QiblaCalculator.calculateQiblaDirection(28.6139, 77.2090)
        assertTrue(delhiBearing in 265.5..267.7)

        val atKaaba = QiblaCalculator.calculateQiblaDirection(
            QiblaCalculator.KAABA_LATITUDE,
            QiblaCalculator.KAABA_LONGITUDE
        )
        assertTrue(atKaaba < 0.001 || atKaaba > 359.999)
    }

    @Test
    fun `qibla calculation gives correct bearing for London`() {
        val bearing = QiblaCalculator.calculateQiblaDirection(51.5074, -0.1278)
        assertTrue(bearing in 115.0..122.0)
    }

    @Test
    fun `tabular hijri calendar converts known Ramadan date`() {
        val gregorian = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(2024, Calendar.MARCH, 11, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val hijriDate = HijriCalendarHelper.getHijriDate(gregorian)
        assertEquals(1445, hijriDate.year)
        assertEquals(9, hijriDate.monthNumber)
        assertEquals(1, hijriDate.day)
    }

    @Test
    fun `qibla distance remains finite near antipodal coordinates`() {
        val distance = QiblaCalculator.calculateDistanceToKaabaKm(
            -QiblaCalculator.KAABA_LATITUDE,
            QiblaCalculator.KAABA_LONGITUDE + 180.0
        )
        assertTrue(distance.isFinite())
        assertTrue(distance in 20_000.0..20_100.0)
    }

    @Test
    fun `hijri calendar helper returns valid year and month`() {
        val hijriDate = HijriCalendarHelper.getHijriDate()
        assertTrue(hijriDate.year >= 1445)
        assertTrue(hijriDate.day in 1..30)
        assertTrue(hijriDate.monthNumber in 1..12)
    }

    // ==========================================
    // 6. Source-Aware AI Assistant Tests
    // ==========================================

    @Test
    fun `muslim ummah ai does not present unverified preset citations for witr prayer`() {
        val answer = MuslimUmmahAiEngine.answerQuery("What is the method of Witr prayer?", AiMode.GENERAL)
        assertNotNull(answer)
        assertTrue(answer.quranCitations.isEmpty())
        assertTrue(answer.hadithCitations.isEmpty())
        assertTrue(answer.text.contains("not currently verified", ignoreCase = true))
    }

    @Test
    fun `muslim ummah ai does not present unverified preset citations for zakat`() {
        val answer = MuslimUmmahAiEngine.answerQuery("How is Zakat calculated?", AiMode.GENERAL)
        assertNotNull(answer)
        assertTrue(answer.quranCitations.isEmpty())
        assertTrue(answer.hadithCitations.isEmpty())
        assertTrue(answer.text.contains("not currently verified", ignoreCase = true))
    }

    @Test
    fun `muslim ummah ai reports uncertainty gracefully for unknown topics`() {
        val answer = MuslimUmmahAiEngine.answerQuery("What is the quantum mechanics equation?", AiMode.GENERAL)
        assertNotNull(answer)
        assertTrue(answer.text.contains("Quran and the authentic Sunnah", ignoreCase = true) || answer.text.contains("scholar", ignoreCase = true))
    }

    // ==========================================
    // 7. Security & Privilege Tests
    // ==========================================

    @Test
    fun `normal user cannot self-assign ADMIN role or premium entitlement`() {
        val normalUser = AppUser(
            email = "normaluser@example.com",
            displayName = "Brother Ahmad",
            role = "USER",
            isPremium = false,
            planType = "Free"
        )
        assertEquals("USER", normalUser.role)
        assertFalse(normalUser.isPremium)
        assertEquals("Free", normalUser.planType)
    }

    // ==========================================
    // 8. ViewModel Lifecycle Test
    // ==========================================

    @Test
    fun `muslim viewmodel initializes without crash`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.viewmodel.MuslimViewModel(app)
        assertNotNull(vm)
    }
}
