package com.anu.dashboardwidget.data

import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationFlagFilter
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import com.anu.dashboardwidget.service.NotificationContentExtractor
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

data class NotificationRuleDisplayResult(
    val forceIncludeInWidget: Boolean = false,
    val hideFromWidget: Boolean = false,
    val isPinned: Boolean = false,
    val highlightColorArgb: Int? = null
)

object NotificationRuleEngine {

    private class CachedRegex(val regex: Regex?)

    private const val OTP_KEYWORD_PATTERN =
        "\\b(?:otp|code|passcode|pin|verification|verify|security|login|sign[ -]?in|2fa|auth|one[- ]?time|token)\\b"
    private val OTP_KEYWORD_REGEX = Regex("(?i)$OTP_KEYWORD_PATTERN")
    private val OTP_AFTER_KEYWORD_REGEX = Regex("(?i)$OTP_KEYWORD_PATTERN[^\\d\\n]{0,24}\\b(\\d{4,8})\\b")
    private val OTP_BEFORE_KEYWORD_REGEX = Regex("(?i)\\b(\\d{4,8})\\b[^\\d\\n]{0,24}$OTP_KEYWORD_PATTERN")
    private val OTP_DIGITS_REGEX = Regex("\\b(\\d{4,8})\\b")
    private const val MAX_CACHED_REGEX = 64
    private const val MAX_REGEX_PATTERN_LENGTH = 256
    private const val MAX_REGEX_INPUT_LENGTH = 2_000

    private val regexCacheLock = Any()
    private val regexCache = object : LinkedHashMap<String, CachedRegex>(MAX_CACHED_REGEX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedRegex>?): Boolean =
            size > MAX_CACHED_REGEX
    }

    fun matches(
        rule: NotificationRule,
        packageName: String,
        title: String,
        text: String,
        isOngoing: Boolean,
        isMedia: Boolean,
        category: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!rule.enabled) return false
        val allowedPackages = rule.effectivePackageNames
        if (allowedPackages.isNotEmpty() && allowedPackages.none { it.equals(packageName, ignoreCase = true) }) {
            return false
        }
        val flagMatches = when (rule.flagFilter) {
            NotificationFlagFilter.ANY -> true
            NotificationFlagFilter.ONGOING_ONLY -> isOngoing
            NotificationFlagFilter.NON_ONGOING_ONLY -> !isOngoing
            NotificationFlagFilter.MEDIA_ONLY -> isMedia
            NotificationFlagFilter.NON_MEDIA_ONLY -> !isMedia
        }
        if (!flagMatches) return false
        if (!rule.categoryFilter.matchesCategory(category)) return false
        if (rule.timeWindowEnabled && !isWithinTimeWindow(rule.startMinuteOfDay, rule.endMinuteOfDay, nowMillis, zone)) {
            return false
        }
        if (!matchesText(rule.titleMatchMode, rule.titlePattern, title)) return false
        if (!matchesText(rule.textMatchMode, rule.textPattern, text)) return false
        return true
    }

    fun matchingRules(
        rules: List<NotificationRule>,
        packageName: String,
        title: String,
        text: String,
        isOngoing: Boolean,
        isMedia: Boolean,
        category: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<NotificationRule> =
        rules.filter { matches(it, packageName, title, text, isOngoing, isMedia, category, nowMillis, zone) }

    fun evaluateDisplay(
        notification: ActiveNotificationItem,
        rules: List<NotificationRule>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): NotificationRuleDisplayResult {
        if (rules.isEmpty()) return NotificationRuleDisplayResult()
        var forceInclude = false
        var hideFromWidget = false
        var pinned = false
        var highlightColor: Int? = null
        val matchText = NotificationContentExtractor.extractRuleMatchText(
            notification.messages,
            notification.text
        )
        for (rule in rules) {
            if (!matches(
                    rule = rule,
                    packageName = notification.packageName,
                    title = notification.title,
                    text = matchText,
                    isOngoing = notification.isOngoing,
                    isMedia = notification.isMedia,
                    category = notification.category,
                    nowMillis = nowMillis,
                    zone = zone
                )
            ) continue
            if (rule.actionIncludeInWidget) forceInclude = true
            if (rule.actionHideFromWidget) hideFromWidget = true
            if (rule.actionPinToTop) pinned = true
            if (rule.actionHighlight && highlightColor == null) highlightColor = rule.highlightColorArgb
        }
        return NotificationRuleDisplayResult(
            forceIncludeInWidget = forceInclude,
            hideFromWidget = hideFromWidget && !forceInclude,
            isPinned = pinned,
            highlightColorArgb = highlightColor
        )
    }

    fun computeNextTimeWindowBoundaryMillis(
        rules: List<NotificationRule>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val today = nowZdt.toLocalDate()
        var earliest: Long? = null

        for (rule in rules) {
            if (!rule.enabled || !rule.timeWindowEnabled) continue
            val s = rule.startMinuteOfDay.coerceIn(0, 1439)
            val e = rule.endMinuteOfDay.coerceIn(0, 1439)
            // Skip 24-hour full-coverage windows whose active state never flips.
            val endExclusive = (e + 1) % 1440
            if ((s == 0 && e == 1439) || (s > e && endExclusive == s)) continue

            val candidates = intArrayOf(s, endExclusive)
            for (minOfDay in candidates) {
                val time = LocalTime.of(minOfDay / 60, minOfDay % 60)
                var candidateMs = today.atTime(time).atZone(zone).toInstant().toEpochMilli()
                if (candidateMs <= nowMillis) {
                    candidateMs = today.plusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
                }
                if (earliest == null || candidateMs < earliest) {
                    earliest = candidateMs
                }
            }
        }
        return earliest
    }

    fun extractOtpCode(title: String, body: String, allowBareDigitsFallback: Boolean = false): String? {
        val combined = "$title\n$body"
        if (OTP_KEYWORD_REGEX.containsMatchIn(combined)) {
            OTP_AFTER_KEYWORD_REGEX.find(combined)?.groupValues?.getOrNull(1)?.let { return it }
            OTP_BEFORE_KEYWORD_REGEX.find(combined)?.groupValues?.getOrNull(1)?.let { return it }
            OTP_DIGITS_REGEX.find(combined)?.groupValues?.getOrNull(1)?.let { return it }
        }
        if (allowBareDigitsFallback) {
            return OTP_DIGITS_REGEX.find(combined)?.groupValues?.getOrNull(1)
        }
        return null
    }

    private fun isWithinTimeWindow(startMin: Int, endMin: Int, nowMillis: Long, zone: ZoneId): Boolean {
        val localTime = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalTime()
        val currentMin = localTime.hour * 60 + localTime.minute
        val s = startMin.coerceIn(0, 1439)
        val e = endMin.coerceIn(0, 1439)
        return if (s <= e) currentMin in s..e else (currentMin >= s || currentMin <= e)
    }

    private fun getCompiledRegex(pattern: String): Regex? {
        val existing = synchronized(regexCacheLock) { regexCache[pattern] }
        if (existing != null) return existing.regex
        val compiled = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
        synchronized(regexCacheLock) {
            regexCache[pattern] = CachedRegex(compiled)
        }
        return compiled
    }

    private fun matchesText(mode: NotificationTextMatchMode, pattern: String, target: String): Boolean {
        if (mode == NotificationTextMatchMode.IGNORE) return true
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return true
        return when (mode) {
            NotificationTextMatchMode.IGNORE -> true
            NotificationTextMatchMode.CONTAINS -> target.contains(trimmed, ignoreCase = true)
            NotificationTextMatchMode.STARTS_WITH -> target.trimStart().startsWith(trimmed, ignoreCase = true)
            NotificationTextMatchMode.REGEX -> {
                if (trimmed.length > MAX_REGEX_PATTERN_LENGTH) return false
                val compiled = getCompiledRegex(trimmed) ?: return false
                val bounded = if (target.length > MAX_REGEX_INPUT_LENGTH) target.substring(0, MAX_REGEX_INPUT_LENGTH) else target
                runCatching { compiled.containsMatchIn(bounded) }.getOrDefault(false)
            }
        }
    }
}
