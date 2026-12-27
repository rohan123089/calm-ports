package com.rohan.calmports.calendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.rohan.calmports.home.CalEvent
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads the phone's calendar provider, which holds every Google calendar you have signed in with and ticked
 * as visible. Read only: Kula owns the Google Calendar connection and writes the events.
 */
object CalendarReader {
    fun granted(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun events(ctx: Context, today: LocalDate, days: Int, zone: ZoneId): List<CalEvent> = read(ctx, today, days, zone).orEmpty()

    /** Null if the calendar could not be read, which is not the same as having nothing on. */
    fun read(ctx: Context, today: LocalDate, days: Int, zone: ZoneId): List<CalEvent>? {
        if (!granted(ctx)) return emptyList()
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // All-day events sit on UTC midnights, so reach a day either side and let Agenda trim.
        val to = today.plusDays(days + 1L).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, from - DAY)
            android.content.ContentUris.appendId(it, to)
        }.build()
        val out = mutableListOf<CalEvent>()
        val prefs = CalendarPrefs(ctx)
        val off = prefs.off.joinToString(",")
        val on = prefs.on.joinToString(",")
        // What the calendar app shows, except where Calendar settings says otherwise.
        val chosen = "((${CalendarContract.Instances.VISIBLE} = 1" +
            (if (off.isEmpty()) "" else " AND ${CalendarContract.Instances.CALENDAR_ID} NOT IN ($off)") + ")" +
            (if (on.isEmpty()) "" else " OR ${CalendarContract.Instances.CALENDAR_ID} IN ($on)") + ")"
        return runCatching {
            val found = ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.DISPLAY_COLOR,
                ),
                // Leaves out events you said no to and ones that were called off, as calendar apps do.
                chosen +
                    " AND (${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})" +
                    " AND (${CalendarContract.Instances.STATUS} IS NULL OR ${CalendarContract.Instances.STATUS} != ${CalendarContract.Events.STATUS_CANCELED})",
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            ) ?: return@runCatching null
            found.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0)?.trim().orEmpty().ifEmpty { "(no title)" }
                    out += CalEvent(
                        title, c.getLong(1), c.getLong(2), c.getInt(3) == 1, c.getString(4).orEmpty(),
                        eventId = c.getLong(5), location = c.getString(6)?.trim().orEmpty(), color = CalendarColors.of(c.getInt(7)),
                    )
                }
            }
            out
        }.getOrNull()
    }

    private const val DAY = 24L * 60 * 60 * 1000
}
