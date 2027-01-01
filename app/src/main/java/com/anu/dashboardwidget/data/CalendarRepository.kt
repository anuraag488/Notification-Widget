package com.anu.dashboardwidget.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object CalendarRepository {

    private const val TAG = "CalendarRepository"
    private const val LOOKAHEAD_DAYS_MS = 30L * 24L * 60L * 60L * 1000L
    private const val ALL_DAY_LOOKBACK_MS = 24L * 60L * 60L * 1000L
    private val WHITESPACE_REGEX = Regex("\\s+")

    private data class LocaleFormatters(
        val localeTag: String,
        val time24h: DateTimeFormatter,
        val time12h: DateTimeFormatter,
        val day: DateTimeFormatter,
        val monthDay: DateTimeFormatter,
        val dayMonthDay: DateTimeFormatter
    )

    @Volatile
    private var cachedFormatters: LocaleFormatters? = null

    private fun currentFormatters(): LocaleFormatters {
        val locale = Locale.getDefault()
        val tag = locale.toLanguageTag()
        cachedFormatters?.takeIf { it.localeTag == tag }?.let { return it }
        return LocaleFormatters(
            localeTag = tag,
            time24h = DateTimeFormatter.ofPattern("HH:mm", locale),
            time12h = DateTimeFormatter.ofPattern("h:mm a", locale),
            day = DateTimeFormatter.ofPattern("EEE", locale),
            monthDay = DateTimeFormatter.ofPattern("MMM d", locale),
            dayMonthDay = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
        ).also { cachedFormatters = it }
    }

    fun formatLocalTime(
        epochMillis: Long,
        is24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val fmts = currentFormatters()
        val fmt = if (is24Hour) fmts.time24h else fmts.time12h
        return Instant.ofEpochMilli(epochMillis).atZone(zone).format(fmt)
    }

    fun formatDayMonthDay(date: LocalDate): String =
        date.format(currentFormatters().dayMonthDay)

    fun hasCalendarPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun loadUpcomingEvents(
        context: Context,
        limit: Int = 3,
        nowMillis: Long = System.currentTimeMillis()
    ): List<UpcomingCalendarEvent> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermission(context) || limit <= 0) return@withContext emptyList()

        val queryStart = nowMillis - ALL_DAY_LOOKBACK_MS
        val queryEnd = nowMillis + LOOKAHEAD_DAYS_MS
        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, queryStart)
        ContentUris.appendId(uriBuilder, queryEnd)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS
        )

        val selection = "${CalendarContract.Instances.VISIBLE} = 1"
        val sortOrder = "${CalendarContract.Instances.BEGIN} ASC, ${CalendarContract.Instances.END} ASC"
        val localZone = ZoneId.systemDefault()
        val todayLocal = Instant.ofEpochMilli(nowMillis).atZone(localZone).toLocalDate()

        val results = mutableListOf<UpcomingCalendarEvent>()
        val seenKeys = HashSet<Pair<Long, Long>>()
        val seenContentKeys = HashSet<String>()

        try {
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idxEventId = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val idxTitle = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val idxBegin = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val idxEnd = cursor.getColumnIndex(CalendarContract.Instances.END)
                val idxAllDay = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val idxColor = cursor.getColumnIndex(CalendarContract.Instances.DISPLAY_COLOR)
                val idxStatus = cursor.getColumnIndex(CalendarContract.Instances.SELF_ATTENDEE_STATUS)

                while (cursor.moveToNext()) {
                    val status = if (idxStatus >= 0) cursor.getInt(idxStatus) else 0
                    if (status == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val eventId = if (idxEventId >= 0) cursor.getLong(idxEventId) else continue
                    val begin = if (idxBegin >= 0) cursor.getLong(idxBegin) else continue
                    val end = if (idxEnd >= 0) cursor.getLong(idxEnd) else begin
                    val allDay = if (idxAllDay >= 0) cursor.getInt(idxAllDay) != 0 else false

                    if (allDay) {
                        val startUtcDate = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                        val rawEndUtcDate = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate()
                        val effectiveEndUtcDate = if (rawEndUtcDate.isAfter(startUtcDate)) rawEndUtcDate else startUtcDate.plusDays(1)
                        if (!effectiveEndUtcDate.isAfter(todayLocal)) continue
                    } else if (end <= nowMillis) {
                        continue
                    }

                    if (!seenKeys.add(eventId to begin)) continue

                    val title = if (idxTitle >= 0) cursor.getString(idxTitle)?.trim().orEmpty() else ""
                    val normalizedTitle = title.replace(WHITESPACE_REGEX, " ").lowercase(Locale.ROOT)
                    if (normalizedTitle.isNotEmpty()) {
                        val contentKey = if (allDay) {
                            val startUtcDay = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                            "allday|$normalizedTitle|$startUtcDay"
                        } else {
                            "timed|$normalizedTitle|${begin / 60_000L}|${end / 60_000L}"
                        }
                        if (!seenContentKeys.add(contentKey)) continue
                    }
                    val color = if (idxColor >= 0) cursor.getInt(idxColor) else 0xFF5B9BFF.toInt()
                    results.add(
                        UpcomingCalendarEvent(
                            eventId = eventId,
                            title = title.ifEmpty { "(No title)" },
                            beginMillis = begin,
                            endMillis = end,
                            allDay = allDay,
                            displayColor = color
                        )
                    )
                }
            }
        } catch (err: Throwable) {
            if (err is CancellationException) throw err
            AppLogger.w(TAG, "Failed to query calendar events", err)
        }

        results.sortedBy { event ->
            if (event.allDay) {
                Instant.ofEpochMilli(event.beginMillis)
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
                    .atStartOfDay(localZone)
                    .toInstant()
                    .toEpochMilli()
            } else {
                event.beginMillis
            }
        }.take(limit)
    }

    fun formatEventSchedule(
        event: UpcomingCalendarEvent,
        is24Hour: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val fmts = currentFormatters()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val tomorrow = today.plusDays(1)
        val timeFmt = if (is24Hour) fmts.time24h else fmts.time12h

        fun dayLabel(date: LocalDate): String = when {
            date == today -> "Today"
            date == tomorrow -> "Tomorrow"
            date.isAfter(today) && !date.isAfter(today.plusDays(6)) -> date.format(fmts.day)
            else -> date.format(fmts.monthDay)
        }

        if (event.allDay) {
            val startDate = Instant.ofEpochMilli(event.beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val effectiveDate = if (startDate.isBefore(today)) today else startDate
            return "${dayLabel(effectiveDate)} • All day"
        }

        val startZdt = Instant.ofEpochMilli(event.beginMillis).atZone(zone)
        if (nowMillis in event.beginMillis until event.endMillis) {
            val endStr = Instant.ofEpochMilli(event.endMillis).atZone(zone).format(timeFmt)
            return "Now • until $endStr"
        }
        return "${dayLabel(startZdt.toLocalDate())} • ${startZdt.format(timeFmt)}"
    }

    fun formatCompactEventSchedule(
        event: UpcomingCalendarEvent,
        is24Hour: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val fmts = currentFormatters()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val tomorrow = today.plusDays(1)
        val timeFmt = if (is24Hour) fmts.time24h else fmts.time12h

        if (event.allDay) {
            val startDate = Instant.ofEpochMilli(event.beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val effectiveDate = if (startDate.isBefore(today)) today else startDate
            return when {
                effectiveDate == today -> "Today"
                effectiveDate == tomorrow -> "Tmrw"
                effectiveDate.isAfter(today) && !effectiveDate.isAfter(today.plusDays(6)) -> effectiveDate.format(fmts.day)
                else -> effectiveDate.format(fmts.monthDay)
            }
        }

        if (nowMillis in event.beginMillis until event.endMillis) {
            return "Now"
        }

        val startZdt = Instant.ofEpochMilli(event.beginMillis).atZone(zone)
        val startDate = startZdt.toLocalDate()
        return when {
            startDate == today -> startZdt.format(timeFmt)
            startDate == tomorrow -> "Tmrw ${startZdt.format(timeFmt)}"
            startDate.isAfter(today) && !startDate.isAfter(today.plusDays(6)) ->
                "${startDate.format(fmts.day)} ${startZdt.format(timeFmt)}"
            else -> startDate.format(fmts.monthDay)
        }
    }

    fun buildOpenEventIntent(eventId: Long, beginMillis: Long, endMillis: Long): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            data = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildOpenCalendarIntent(nowMillis: Long = System.currentTimeMillis()): Intent {
        val uri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time")
            .appendPath(nowMillis.toString())
            .build()
        return Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun computeNextBoundaryMillis(
        events: List<UpcomingCalendarEvent>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val nextMidnight = Instant.ofEpochMilli(nowMillis)
            .atZone(zone)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

        var earliest = nextMidnight
        for (ev in events) {
            if (ev.allDay) continue
            if (ev.beginMillis > nowMillis && ev.beginMillis < earliest) {
                earliest = ev.beginMillis
            }
            if (ev.endMillis > nowMillis && ev.endMillis < earliest) {
                earliest = ev.endMillis
            }
        }
        return earliest
    }
}
