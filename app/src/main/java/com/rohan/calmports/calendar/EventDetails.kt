package com.rohan.calmports.calendar

import android.accounts.AccountManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.text.HtmlCompat
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where an event is kept: the app that put it on the phone. */
data class EventSource(
    /** As you'd say it, such as Google Calendar or Outlook. Empty if the phone doesn't say. */
    val name: String,
    /** The app to open it in, if it's installed. */
    val app: String? = null,
    /** That app can show this very event. If not, it can only be opened at its front page. */
    val showsEvent: Boolean = false,
)

/** Everything the calendar holds about one event, read when you open it. */
data class EventDetails(
    /** As it stands now. Its title, time or place may have changed since the list was read. */
    val item: AgendaItem,
    val source: EventSource,
    val calendar: String,
    val account: String,
    val notes: String = "",
    val guests: List<String> = emptyList(),
    val repeats: Boolean = false,
    val links: List<EventLink> = emptyList(),
)

data class EventLink(val label: String, val url: String)

object EventWords {
    private val URL = Regex("""https?://[^\s<>"'\\]+""")
    private val TAG = Regex("""<(br|p|a|b|i|u|ul|ol|li|div|span|html)\b[^>]*>""", RegexOption.IGNORE_CASE)
    /** Google adds this link to events it makes itself. It only goes to the calendar. */
    private val CHROME = setOf("g.co", "calendar.google.com")
    private val meetings = listOf("zoom.us" to "Zoom", "meet.google.com" to "Google Meet", "teams.microsoft.com" to "Teams", "teams.live.com" to "Teams", "webex.com" to "Webex")
    private val sites = listOf(
        "instructure.com" to "Canvas", "eventbrite.com" to "Eventbrite", "partiful.com" to "Partiful", "lu.ma" to "Luma", "luma.com" to "Luma",
        "opentable.com" to "OpenTable", "resy.com" to "Resy", "groupme.com" to "GroupMe", "docs.google.com" to "Google Docs", "drive.google.com" to "Google Drive",
    )

    fun links(vararg texts: String): List<EventLink> = texts.flatMap { t -> URL.findAll(t.replace("&amp;", "&")).map { it.value.trimEnd('.', ',', ')', ']', ';', ':') } }
        .distinct()
        .mapNotNull { url ->
            val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').lowercase().removePrefix("www.")
            fun named(list: List<Pair<String, String>>) = list.firstOrNull { host == it.first || host.endsWith("." + it.first) }?.second
            if (host.isEmpty() || host in CHROME) null
            else EventLink(named(meetings)?.let { "Join on $it" } ?: "Open ${named(sites) ?: host}", url)
        }
        .distinctBy { it.label }
        .take(6)

    /** Notes can be plain text or a web page. Either way, only the words are shown. */
    fun plain(notes: String): String =
        (if (TAG.containsMatchIn(notes)) HtmlCompat.fromHtml(notes, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() else notes)
            .replace('\u00A0', ' ').replace(Regex("""\n{3,}"""), "\n\n").trim()

    /** The day and time in words. A year is only given when it isn't this one. */
    fun time(item: AgendaItem, zone: ZoneId, today: LocalDate): Pair<String, String> {
        fun day(d: LocalDate, short: Boolean) = d.format(DateTimeFormatter.ofPattern((if (short) "EEE d MMM" else "EEEE d MMMM") + if (d.year == today.year) "" else " yyyy", Locale.getDefault()))
        if (item.kind == Kind.Todo) return (runCatching { day(LocalDate.parse(item.day), false) }.getOrNull() ?: "No day") to item.time
        val at = if (item.allDay) ZoneOffset.UTC else zone
        val from = Instant.ofEpochMilli(item.startMs).atZone(at)
        val to = Instant.ofEpochMilli(maxOf(item.endMs, item.startMs)).atZone(at)
        val clock = DateTimeFormatter.ofPattern("HH:mm")
        if (item.allDay) {
            val last = maxOf(from.toLocalDate(), to.minusNanos(1).toLocalDate())
            return (if (last == from.toLocalDate()) day(last, false) else "${day(from.toLocalDate(), true)} to ${day(last, true)}") to "All day"
        }
        return when {
            from == to -> day(from.toLocalDate(), false) to from.format(clock)
            from.toLocalDate() == to.toLocalDate() -> day(from.toLocalDate(), false) to "${from.format(clock)} to ${to.format(clock)}"
            else -> "${day(from.toLocalDate(), true)}, ${from.format(clock)}" to "to ${day(to.toLocalDate(), true)}, ${to.format(clock)}"
        }
    }

    /** What the account type says, for the ones that don't name themselves well. */
    fun known(accountType: String): Pair<String, String?>? = when {
        accountType == "com.google" -> "Google Calendar" to "com.google.android.calendar"
        accountType.startsWith("com.microsoft.office.outlook") -> "Outlook" to "com.microsoft.office.outlook"
        accountType == CalendarContract.ACCOUNT_TYPE_LOCAL -> "This phone" to null
        accountType.endsWith(".exchange") || accountType.endsWith(".eas") -> "Exchange" to null
        else -> null
    }
}

object EventReader {
    /** Null inside a success means the event is gone. A failure means it could not be read. */
    fun read(ctx: Context, item: AgendaItem): Result<EventDetails?> = runCatching {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, item.eventId)
        val c = ctx.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Events.TITLE, CalendarContract.Events.EVENT_LOCATION, CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.CALENDAR_DISPLAY_NAME, CalendarContract.Events.ACCOUNT_NAME, CalendarContract.Events.ACCOUNT_TYPE,
                CalendarContract.Events.RRULE, CalendarContract.Events.RDATE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND,
                CalendarContract.Events.ALL_DAY, CalendarContract.Events.DISPLAY_COLOR, CalendarContract.Events.STATUS, CalendarContract.Events.DELETED,
            ),
            null, null, null,
        ) ?: error("no answer")
        c.use {
            if (!c.moveToFirst() || c.getInt(13) == 1 || !c.isNull(12) && c.getInt(12) == CalendarContract.Events.STATUS_CANCELED) return@runCatching null
            fun text(i: Int) = c.getString(i)?.trim().orEmpty()
            val repeats = text(6).isNotEmpty() || text(7).isNotEmpty()
            // A repeating event only holds its first time, so the one you tapped keeps its own.
            val moved = !repeats && !c.isNull(8) && !c.isNull(9)
            val now = item.copy(
                title = text(0).ifEmpty { "(no title)" }, location = text(1), color = CalendarColors.of(c.getInt(11)),
                startMs = if (moved) c.getLong(8) else item.startMs, endMs = if (moved) c.getLong(9) else item.endMs,
                allDay = c.getInt(10) == 1,
            )
            val raw = text(2)
            EventDetails(
                now, source(ctx, text(5), item.eventId), calendar = text(3), account = text(4).takeIf { '@' in it }.orEmpty(),
                notes = EventWords.plain(raw), guests = guests(ctx, item.eventId), repeats = repeats, links = EventWords.links(text(1), raw),
            )
        }
    }

    private fun guests(ctx: Context, id: Long): List<String> = runCatching {
        ctx.contentResolver.query(
            CalendarContract.Attendees.CONTENT_URI,
            arrayOf(CalendarContract.Attendees.ATTENDEE_NAME, CalendarContract.Attendees.ATTENDEE_EMAIL),
            "${CalendarContract.Attendees.EVENT_ID} = ?", arrayOf(id.toString()), null,
        )?.use { c ->
            buildList { while (c.moveToNext()) (c.getString(0)?.trim().orEmpty().ifEmpty { c.getString(1).orEmpty() }).let { if (it.isNotEmpty()) add(it) } }
        }
    }.getOrNull().orEmpty().distinct()

    /** Finds the app an account belongs to, so any calendar app is named rightly and not only the common ones. */
    fun owner(ctx: Context, type: String): Pair<String, String?> {
        val pm = ctx.packageManager
        val known = EventWords.known(type)
        val owner = known?.second ?: if (known != null) null else
            runCatching { AccountManager.get(ctx).authenticatorTypes.firstOrNull { it.type == type }?.packageName }.getOrNull()
        val app = owner?.takeIf { runCatching { pm.getApplicationInfo(it, 0).enabled }.getOrDefault(false) }
        val name = known?.first ?: app?.let { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() }.getOrNull() }.orEmpty()
        return name to app
    }

    private fun source(ctx: Context, type: String, eventId: Long): EventSource {
        val pm = ctx.packageManager
        val (name, app) = owner(ctx, type)
        val view = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)).setPackage(app)
        val shows = app != null && runCatching { view.resolveActivity(pm) != null }.getOrDefault(false)
        val opens = shows || app != null && pm.getLaunchIntentForPackage(app) != null
        return EventSource(name, app.takeIf { opens }, shows)
    }
}
