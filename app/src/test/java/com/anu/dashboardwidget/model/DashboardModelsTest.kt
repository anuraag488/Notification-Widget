package com.anu.dashboardwidget.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardModelsTest {

    @Test
    fun dashboardSettingsSanitized_clampsAndCompletesOrderLists() {
        val raw = DashboardSettings(
            weatherUpdateIntervalMinutes = 1,
            maxVisibleNotifications = 999,
            backgroundOpacityPercent = -10,
            weatherInfoOrder = listOf(WeatherInfoField.WIND, WeatherInfoField.WIND),
            bottomBarItemOrder = listOf(BottomBarItem.SETTINGS)
        )
        val clean = raw.sanitized()
        assertEquals(DashboardDefaults.MIN_UPDATE_MINUTES, clean.weatherUpdateIntervalMinutes)
        assertEquals(DashboardDefaults.MAX_NOTIF_COUNT, clean.maxVisibleNotifications)
        assertEquals(0, clean.backgroundOpacityPercent)
        assertEquals(WeatherInfoField.entries.size, clean.weatherInfoOrder.size)
        assertEquals(WeatherInfoField.WIND, clean.weatherInfoOrder.first())
        assertEquals(BottomBarItem.entries.size, clean.bottomBarItemOrder.size)
        assertEquals(BottomBarItem.SETTINGS, clean.bottomBarItemOrder.first())
    }

    @Test
    fun notificationRuleSanitized_clampsMinutesAndSnooze() {
        val rule = NotificationRule(
            id = "r1",
            name = "   ",
            packageNames = listOf(" com.a ", "", "com.a"),
            startMinuteOfDay = -5,
            endMinuteOfDay = 2000,
            snoozeDurationMinutes = 1
        ).sanitized()
        assertEquals("Rule", rule.name)
        assertEquals(listOf("com.a"), rule.packageNames)
        assertEquals(0, rule.startMinuteOfDay)
        assertEquals(1439, rule.endMinuteOfDay)
        assertEquals(DashboardDefaults.MIN_SNOOZE_MINUTES, rule.snoozeDurationMinutes)
    }

    @Test
    fun mediaProgressInfo_interpolatesPlayingAndClampsAtDuration() {
        val playing = MediaProgressInfo(
            positionMs = 10_000L,
            durationMs = 30_000L,
            playbackSpeed = 1.5f,
            updateTimeElapsedMs = 1_000L,
            isPlaying = true
        )
        assertEquals(16_000L, playing.currentPositionMs(5_000L))
        assertEquals(30_000L, playing.currentPositionMs(100_000L))

        val paused = playing.copy(isPlaying = false)
        assertEquals(10_000L, paused.currentPositionMs(5_000L))
    }
}
