package com.seekit.siz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "what's on my calendar today/tomorrow/this week" — read-only. Pure parsing/range logic. */
internal enum class CalendarRange(val label: String) { TODAY("Today"), TOMORROW("Tomorrow"), WEEK("This week") }

internal object CalendarReadRequest {
    private val readPattern = Regex(
        "\\b(what'?s|what is|what|show|list|check|any|do i have)\\b[^.?!]*\\b(calendar|schedule|events?|meetings?)\\b" +
            "|\\b(calendar|schedule)\\b[^.?!]*\\b(today|tomorrow|this week|week)\\b" +
            "|\\bmy (calendar|schedule|events?)\\b" +
            // "do I have anything plan(ned) for tomorrow" — no calendar noun, still a calendar read.
            "|\\b(do i have|have i got|is there|are there)\\b[^.?!]*\\b(anything|something|any|plans?|planned|events?|meetings?)\\b[^.?!]*\\b(today|tomorrow|this week)\\b" +
            "|\\b(anything|something)\\b[^.?!]*\\b(planned|on)\\b[^.?!]*\\b(today|tomorrow|this week)\\b" +
            "|\\b(what'?s|what is|what are|show|list|check)\\b[^.?!]*\\b(my plans?|planned)\\b[^.?!]*\\b(today|tomorrow|this week)\\b" +
            "|\\bmy plans?\\b[^.?!]*\\b(today|tomorrow|this week)\\b" +
            "|\\bam i (free|busy)\\b[^.?!]*\\b(today|tomorrow|this week)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val createPattern = Regex(
        "\\b(add|create|set up|schedule|book|new)\\b[^.?!]*\\b(event|meeting|calendar)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun parse(raw: String): CalendarRange? {
        val text = raw.trim()
        if (createPattern.containsMatchIn(text) && !Regex("\\b(what|show|list|check)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            return null // "add lunch to my calendar" stays with the existing composer flow
        }
        if (!readPattern.containsMatchIn(text)) return null
        return when {
            Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> CalendarRange.TOMORROW
            Regex("\\b(this week|week|next 7 days)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> CalendarRange.WEEK
            else -> CalendarRange.TODAY
        }
    }

    /** [beginMs, endMs) in the given zone, starting at local midnight. */
    fun window(range: CalendarRange, today: LocalDate, zone: ZoneId): Pair<Long, Long> {
        val start = when (range) {
            CalendarRange.TODAY, CalendarRange.WEEK -> today
            CalendarRange.TOMORROW -> today.plusDays(1)
        }
        val days = if (range == CalendarRange.WEEK) 7L else 1L
        val begin = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = start.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()
        return begin to end
    }
}

internal data class CalendarEventItem(
    val eventId: Long,
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val location: String = "",
) {
    fun subtitle(zone: ZoneId): String {
        val day = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
        val time = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
        val begin = Instant.ofEpochMilli(beginMs).atZone(zone)
        val whenText = if (allDay) "${day.format(begin)} · All day"
            else "${day.format(begin)} · ${time.format(begin)}–${time.format(Instant.ofEpochMilli(endMs).atZone(zone))}"
        return if (location.isBlank()) whenText else "$whenText · $location"
    }
}

internal object CalendarCards {
    fun card(range: CalendarRange, events: List<CalendarEventItem>, zone: ZoneId): SizListCard = SizListCard(
        title = "Calendar · ${range.label}",
        headline = when {
            events.isEmpty() -> ""
            events.size == 1 -> "1 event"
            else -> "${events.size} events"
        },
        rows = events.take(12).map { event ->
            SizListRow(
                id = "event-${event.eventId}-${event.beginMs}",
                title = event.title.ifBlank { "(No title)" },
                subtitle = event.subtitle(zone),
                actionLabel = "Open",
                action = SizRowAction.OpenCalendarEvent(event.eventId, event.beginMs),
            )
        },
        emptyText = when (range) {
            CalendarRange.TODAY -> "Nothing on your calendar today."
            CalendarRange.TOMORROW -> "Nothing on your calendar tomorrow."
            CalendarRange.WEEK -> "Nothing on your calendar this week."
        },
        footer = "Read on this phone · tap an event to open it",
    )
}

/** Read-only CalendarContract.Instances reader. Opt-in: never requests permission itself. */
internal object CalendarReader {
    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun read(context: Context, range: CalendarRange, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEventItem> {
        check(granted(context)) { "Calendar permission not granted" }
        val (begin, end) = CalendarReadRequest.window(range, LocalDate.now(zone), zone)
        val uri: Uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(begin.toString()).appendPath(end.toString()).build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val events = mutableListOf<CalendarEventItem>()
        context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")
            ?.use { cursor ->
                while (cursor.moveToNext() && events.size < 25) {
                    events += CalendarEventItem(
                        eventId = cursor.getLong(0),
                        title = cursor.getString(1).orEmpty(),
                        beginMs = cursor.getLong(2),
                        endMs = cursor.getLong(3),
                        allDay = cursor.getInt(4) != 0,
                        location = cursor.getString(5).orEmpty(),
                    )
                }
            }
        return events
    }
}
