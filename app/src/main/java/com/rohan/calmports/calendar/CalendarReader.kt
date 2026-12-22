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

    fun events(ctx: Context, today: LocalDate, days: Int, zone: ZoneId): List<CalEvent> {
        if (!granted(ctx)) return emptyList()
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // All-day events sit on UTC midnights, so reach a day either side and let Agenda trim.
        val to = today.plusDays(days + 1L).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, from - DAY)
            android.content.ContentUris.appendId(it, to)
        }.build()
        val out = mutableListOf<CalEvent>()
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.EVENT_LOCATION,
                ),
                "${CalendarContract.Instances.VISIBLE} = 1",
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0)?.trim().orEmpty().ifEmpty { "(no title)" }
                    out += CalEvent(
                        title, c.getLong(1), c.getLong(2), c.getInt(3) == 1, c.getString(4).orEmpty(),
                        eventId = c.getLong(5), location = c.getString(6)?.trim().orEmpty(),
                    )
                }
            }
        }
        return out
    }

    private const val DAY = 24L * 60 * 60 * 1000
}
