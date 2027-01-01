package com.anu.dashboardwidget.data

import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationCategoryFilter
import com.anu.dashboardwidget.model.NotificationFlagFilter
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class NotificationRuleEngineTest {

    private val utc = ZoneOffset.UTC

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).toInstant(utc).toEpochMilli()

    @Test
    fun extractOtpCode_extractsRealOtpAndRejectsWordSubstringFalsePositives() {
        assertEquals("482910", NotificationRuleEngine.extractOtpCode("Bank Alert", "Your OTP is 482910 for login"))
        assertEquals("739201", NotificationRuleEngine.extractOtpCode("Verify", "739201 is your verification code"))
        assertEquals("5544", NotificationRuleEngine.extractOtpCode("Security", "Use 2FA code: 5544"))

        // Must NOT match substrings like "shopping" ("pin"), "pincode" ("pin"), "author" ("auth"), "barcode" ("code")
        assertNull(NotificationRuleEngine.extractOtpCode("Shopping App", "Order #123456 arriving at pincode 768001"))
        assertNull(NotificationRuleEngine.extractOtpCode("Library", "Author reference 884422"))
        assertNull(NotificationRuleEngine.extractOtpCode("Parcel", "Scan barcode 992211 at pickup"))
    }

    @Test
    fun matches_handlesDaytimeAndOvernightTimeWindows() {
        val daytimeRule = NotificationRule(
            id = "day",
            timeWindowEnabled = true,
            startMinuteOfDay = 9 * 60,
            endMinuteOfDay = 17 * 60
        )
        assertTrue(
            NotificationRuleEngine.matches(
                rule = daytimeRule,
                packageName = "com.example",
                title = "Hi",
                text = "Body",
                isOngoing = false,
                isMedia = false,
                nowMillis = utcMillis(2027, 1, 1, 12, 0),
                zone = utc
            )
        )
        assertFalse(
            NotificationRuleEngine.matches(
                rule = daytimeRule,
                packageName = "com.example",
                title = "Hi",
                text = "Body",
                isOngoing = false,
                isMedia = false,
                nowMillis = utcMillis(2027, 1, 1, 20, 0),
                zone = utc
            )
        )

        val overnightRule = NotificationRule(
            id = "night",
            timeWindowEnabled = true,
            startMinuteOfDay = 22 * 60,
            endMinuteOfDay = 6 * 60
        )
        assertTrue(
            NotificationRuleEngine.matches(
                rule = overnightRule,
                packageName = "com.example",
                title = "Hi",
                text = "Body",
                isOngoing = false,
                isMedia = false,
                nowMillis = utcMillis(2027, 1, 1, 23, 30),
                zone = utc
            )
        )
        assertTrue(
            NotificationRuleEngine.matches(
                rule = overnightRule,
                packageName = "com.example",
                title = "Hi",
                text = "Body",
                isOngoing = false,
                isMedia = false,
                nowMillis = utcMillis(2027, 1, 2, 5, 45),
                zone = utc
            )
        )
        assertFalse(
            NotificationRuleEngine.matches(
                rule = overnightRule,
                packageName = "com.example",
                title = "Hi",
                text = "Body",
                isOngoing = false,
                isMedia = false,
                nowMillis = utcMillis(2027, 1, 2, 12, 0),
                zone = utc
            )
        )
    }

    @Test
    fun computeNextTimeWindowBoundaryMillis_skipsFullCoverageAndFindsEarliestFlip() {
        val fullDay = NotificationRule(id = "full", timeWindowEnabled = true, startMinuteOfDay = 0, endMinuteOfDay = 1439)
        val fullWrap = NotificationRule(id = "wrap", timeWindowEnabled = true, startMinuteOfDay = 600, endMinuteOfDay = 599)
        val now = utcMillis(2027, 1, 1, 10, 0)
        assertNull(NotificationRuleEngine.computeNextTimeWindowBoundaryMillis(listOf(fullDay, fullWrap), now, utc))

        val windowed = NotificationRule(id = "win", timeWindowEnabled = true, startMinuteOfDay = 9 * 60, endMinuteOfDay = 11 * 60)
        val expectedEndExclusive = utcMillis(2027, 1, 1, 11, 1)
        assertEquals(
            expectedEndExclusive,
            NotificationRuleEngine.computeNextTimeWindowBoundaryMillis(listOf(windowed), now, utc)
        )
    }

    @Test
    fun matches_handlesRegexAndMalformedRegexSafely() {
        val validRegexRule = NotificationRule(
            id = "rx-ok",
            titleMatchMode = NotificationTextMatchMode.REGEX,
            titlePattern = "^urgent:\s+\w+",
            flagFilter = NotificationFlagFilter.NON_ONGOING_ONLY,
            categoryFilter = NotificationCategoryFilter.MESSAGE
        )
        assertTrue(
            NotificationRuleEngine.matches(
                rule = validRegexRule,
                packageName = "com.chat",
                title = "Urgent: Deploy",
                text = "Now",
                isOngoing = false,
                isMedia = false,
                category = "msg"
            )
        )

        val badRegexRule = NotificationRule(
            id = "rx-bad",
            textMatchMode = NotificationTextMatchMode.REGEX,
            textPattern = "[unclosed("
        )
        assertFalse(
            NotificationRuleEngine.matches(
                rule = badRegexRule,
                packageName = "com.chat",
                title = "Test",
                text = "Test",
                isOngoing = false,
                isMedia = false
            )
        )
    }

    @Test
    fun evaluateDisplay_forceIncludeOverridesHide() {
        val notif = ActiveNotificationItem(
            key = "k1",
            packageName = "com.bank",
            appName = "Bank",
            title = "Alert",
            text = "Payment",
            postTime = 1000L,
            isClearable = true,
            isOngoing = false
        )
        val rules = listOf(
            NotificationRule(id = "hide", actionHideFromWidget = true),
            NotificationRule(id = "show", actionIncludeInWidget = true, actionPinToTop = true, actionHighlight = true, highlightColorArgb = 0xFF10B981.toInt())
        )
        val res = NotificationRuleEngine.evaluateDisplay(notif, rules)
        assertTrue(res.forceIncludeInWidget)
        assertFalse(res.hideFromWidget)
        assertTrue(res.isPinned)
        assertEquals(0xFF10B981.toInt(), res.highlightColorArgb)
    }
}
