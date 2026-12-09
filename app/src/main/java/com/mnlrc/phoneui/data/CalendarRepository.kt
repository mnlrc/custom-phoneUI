package com.mnlrc.phoneui.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** One occurrence of an event (recurring events give one per occurrence). */
data class CalEvent(
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String?,
) {
    /** Local days this occurrence covers (all-day events are stored in UTC, so they're converted as dates). */
    fun days(zone: ZoneId = ZoneId.systemDefault()): List<LocalDate> {
        val first: LocalDate
        val last: LocalDate
        if (allDay) {
            first = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
            last = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
        } else {
            first = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
            last = Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(zone).toLocalDate()
        }
        val out = ArrayList<LocalDate>()
        var d = first
        while (!d.isAfter(maxOf(first, last)) && out.size < 62) {
            out += d
            d = d.plusDays(1)
        }
        return out
    }
}

/**
 * Reads events from Android's calendar database. Samsung Calendar keeps its events there
 * (Samsung account, Google and local calendars), so this is the same data it shows.
 */
class CalendarRepository(private val context: Context) {

    private val projection = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.DISPLAY_COLOR,
        CalendarContract.Instances.EVENT_LOCATION,
    )

    /** Event occurrences overlapping [from, to) (epoch millis), from calendars shown in Samsung Calendar. */
    fun instances(from: Long, to: Long): List<CalEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val out = ArrayList<CalEvent>()
        try {
            context.contentResolver.query(
                uri,
                projection,
                "${CalendarContract.Instances.VISIBLE} = 1",
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    out += CalEvent(
                        eventId = c.getLong(0),
                        title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(No title)",
                        begin = c.getLong(2),
                        end = c.getLong(3),
                        allDay = c.getInt(4) != 0,
                        color = c.getInt(5),
                        location = c.getString(6)?.takeIf { it.isNotBlank() },
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission was revoked meanwhile; show nothing.
        }
        return out
    }

    /** Calls [onChange] whenever any calendar data changes. Returns an unregister function. */
    fun watch(onChange: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        return { context.contentResolver.unregisterContentObserver(observer) }
    }
}
