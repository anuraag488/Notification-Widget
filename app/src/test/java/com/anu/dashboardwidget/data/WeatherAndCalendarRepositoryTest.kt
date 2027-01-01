package com.anu.dashboardwidget.data

import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class WeatherAndCalendarRepositoryTest {

    private val utc = ZoneOffset.UTC

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).toInstant(utc).toEpochMilli()

    @Test
    fun weatherCodeMappings_coverStandardConditions() {
        assertEquals("Clear" to "CLEAR", WeatherRepository.mapWmoWeatherCode(0))
        assertEquals("Thunderstorm" to "THUNDERSTORM", WeatherRepository.mapWmoWeatherCode(95))
        assertEquals("Snow" to "SNOW", WeatherRepository.mapWmoWeatherCode(73))

        assertEquals("CLEAR", WeatherRepository.mapOwmConditionType(800, "Clear"))
        assertEquals("HEAVY_RAIN", WeatherRepository.mapOwmConditionType(502, "Rain"))
        assertEquals("RAIN", WeatherRepository.mapOwmConditionType(500, "Rain"))
        assertEquals("THUNDERSTORM", WeatherRepository.mapOwmConditionType(211, "Thunderstorm"))
    }

    @Test
    fun calendarFormatting_handlesNowTodayTomorrowAndAllDay() {
        val now = utcMillis(2027, 1, 1, 10, 0)

        val ongoing = UpcomingCalendarEvent(
            eventId = 1L,
            title = "Standup",
            beginMillis = utcMillis(2027, 1, 1, 9, 30),
            endMillis = utcMillis(2027, 1, 1, 10, 30),
            allDay = false,
            displayColor = 0
        )
        assertEquals("Now • until 10:30", CalendarRepository.formatEventSchedule(ongoing, is24Hour = true, nowMillis = now, zone = utc))
        assertEquals("Now", CalendarRepository.formatCompactEventSchedule(ongoing, is24Hour = true, nowMillis = now, zone = utc))

        val tomorrow = UpcomingCalendarEvent(
            eventId = 2L,
            title = "Review",
            beginMillis = utcMillis(2027, 1, 2, 14, 15),
            endMillis = utcMillis(2027, 1, 2, 15, 0),
            allDay = false,
            displayColor = 0
        )
        assertEquals("Tomorrow • 14:15", CalendarRepository.formatEventSchedule(tomorrow, is24Hour = true, nowMillis = now, zone = utc))
        assertEquals("Tmrw 14:15", CalendarRepository.formatCompactEventSchedule(tomorrow, is24Hour = true, nowMillis = now, zone = utc))

        val multiDayAllDay = UpcomingCalendarEvent(
            eventId = 3L,
            title = "Conference",
            beginMillis = utcMillis(2026, 12, 31, 0, 0),
            endMillis = utcMillis(2027, 1, 3, 0, 0),
            allDay = true,
            displayColor = 0
        )
        assertEquals("Today • All day", CalendarRepository.formatEventSchedule(multiDayAllDay, is24Hour = true, nowMillis = now, zone = utc))
        assertEquals("Today", CalendarRepository.formatCompactEventSchedule(multiDayAllDay, is24Hour = true, nowMillis = now, zone = utc))
    }

    @Test
    fun computeNextBoundaryMillis_picksEarliestEventEdgeBeforeMidnight() {
        val now = utcMillis(2027, 1, 1, 10, 0)
        val midnight = utcMillis(2027, 1, 2, 0, 0)
        assertEquals(midnight, CalendarRepository.computeNextBoundaryMillis(emptyList(), nowMillis = now, zone = utc))

        val events = listOf(
            UpcomingCalendarEvent(1L, "Ongoing", utcMillis(2027, 1, 1, 9, 0), utcMillis(2027, 1, 1, 10, 30), false, 0),
            UpcomingCalendarEvent(2L, "Later", utcMillis(2027, 1, 1, 11, 0), utcMillis(2027, 1, 1, 12, 0), false, 0)
        )
        assertEquals(
            utcMillis(2027, 1, 1, 10, 30),
            CalendarRepository.computeNextBoundaryMillis(events, nowMillis = now, zone = utc)
        )
    }
}
