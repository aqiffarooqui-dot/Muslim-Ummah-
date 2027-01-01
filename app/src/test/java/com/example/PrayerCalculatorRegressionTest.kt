package com.example

import com.example.data.model.CalculationMethod
import com.example.data.model.JuristicMethod
import com.example.data.model.PrayerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Locale

class PrayerCalculatorRegressionTest {

    private val london = ZoneId.of("Europe/London")

    private fun londonCalendar(year: Int, month: Int, day: Int): Calendar =
        Calendar.getInstance(java.util.TimeZone.getTimeZone(london)).apply {
            clear()
            set(year, month - 1, day, 12, 0, 0)
        }

    @Test
    fun londonSpringDstDayKeepsPrayerInstantsOnSelectedLocalDate() {
        val date = LocalDate.of(2026, 3, 29)
        val calendar = londonCalendar(2026, 3, 29)
        val noon = calendar.timeInMillis
        val times = PrayerCalculator.calculateTimes(
            calendar = calendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 1.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            juristic = JuristicMethod.STANDARD,
            nowMillis = noon,
            timezoneId = london.id
        )

        val prayerInstants = listOf(
            times.fajr, times.sunrise, times.dhuhr,
            times.asr, times.maghrib, times.isha
        )
        assertTrue(prayerInstants.zipWithNext().all { (a, b) -> a.timeMillis < b.timeMillis })
        prayerInstants.forEach { prayer ->
            assertEquals(date, java.time.Instant.ofEpochMilli(prayer.timeMillis).atZone(london).toLocalDate())
            val local = java.time.Instant.ofEpochMilli(prayer.timeMillis).atZone(london)
            val expected = String.format(
                Locale.US, "%02d:%02d %s",
                if (local.hour % 12 == 0) 12 else local.hour % 12,
                local.minute,
                if (local.hour < 12) "AM" else "PM"
            )
            assertEquals(expected, prayer.timeString)
        }
    }

    @Test
    fun afterIshaNextPrayerIsTomorrowFajrAndSunriseIsNeverNextSalah() {
        val calendar = londonCalendar(2026, 3, 29)
        val first = PrayerCalculator.calculateTimes(
            calendar = calendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 1.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            juristic = JuristicMethod.HANAFI,
            nowMillis = calendar.timeInMillis,
            timezoneId = london.id
        )
        val afterIsha = PrayerCalculator.calculateTimes(
            calendar = calendar,
            latitude = 51.5074,
            longitude = -0.1278,
            timezoneOffsetHours = 1.0,
            method = CalculationMethod.MUSLIM_WORLD_LEAGUE,
            juristic = JuristicMethod.HANAFI,
            nowMillis = first.isha.timeMillis + 1L,
            timezoneId = london.id
        )

        assertEquals("Fajr", afterIsha.nextPrayer.name)
        assertTrue(afterIsha.nextPrayer.timeMillis > first.isha.timeMillis)
        assertTrue(afterIsha.nextPrayer.timeMillis > afterIsha.currentPrayer.timeMillis)
        assertTrue(afterIsha.nextPrayer.name != "Sunrise")
    }
}
