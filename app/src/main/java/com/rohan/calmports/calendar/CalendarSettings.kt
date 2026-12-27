package com.rohan.calmports.calendar

import android.content.Context
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel

/** One calendar on the phone, with the account and app it belongs to. */
data class PhoneCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val source: String,
    val color: Int,
    /** Shown in calm ports. */
    val shown: Boolean,
    /** Its events are kept on this phone. If not, there is nothing to show. */
    val synced: Boolean = true,
    /** You can write in it, so what is in it is probably yours, not a feed or someone else's. */
    val mine: Boolean = true,
)

data class ColorUse(val color: Int, val about: String)

data class CalendarSettingsUi(
    val granted: Boolean = true,
    /** Null until read. */
    val calendars: List<PhoneCalendar>? = emptyList(),
    val failed: Boolean = false,
    val outlookInstalled: Boolean = false,
    val kulaConnected: Boolean = true,
    val colors: List<ColorUse> = emptyList(),
    val hidden: Set<Int> = emptySet(),
)

interface CalendarSettingsActions {
    fun back() {}
    fun allow() {}
    fun connectKula() {}
    fun toggle(calendar: PhoneCalendar) {}
    fun openOutlook() {}
    fun addAccount() {}
    fun hide(colors: Set<Int>) {}
}

object CalendarList {
    const val OUTLOOK = "Outlook"
    const val GOOGLE = "Google Calendar"

    /** Null if the calendars could not be read. */
    fun read(ctx: Context): List<PhoneCalendar>? {
        if (!CalendarReader.granted(ctx)) return emptyList()
        val prefs = CalendarPrefs(ctx)
        val on = prefs.on
        val off = prefs.off
        return runCatching {
            ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.VISIBLE,
                    CalendarContract.Calendars.SYNC_EVENTS, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                ),
                null, null, null,
            )?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val type = c.getString(3).orEmpty()
                        add(
                            PhoneCalendar(
                                id, c.getString(1)?.trim().orEmpty().ifEmpty { "(no name)" }, c.getString(2).orEmpty(),
                                EventReader.owner(ctx, type).first.ifEmpty { "Other calendars" }, CalendarColors.of(c.getInt(4)),
                                shown = id in on || c.getInt(5) == 1 && id !in off,
                                synced = c.getInt(6) == 1 || type == CalendarContract.ACCOUNT_TYPE_LOCAL,
                                mine = c.getInt(7) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                            ),
                        )
                    }
                }.sortedWith(compareBy({ it.source }, { it.account }, { it.name != it.account }, { it.name.lowercase() }))
            }
        }.getOrNull()
    }

    fun outlook(ctx: Context) = ctx.packageManager.getLaunchIntentForPackage("com.microsoft.office.outlook")
}

/** Every place the calendar page gets things from, which calendars show, and which colors. */
@Composable
fun CalendarSettingsContent(ui: CalendarSettingsUi, actions: CalendarSettingsActions) {
    val calendars = ui.calendars.orEmpty()
    Screen {
        Header("Calendar settings", onBack = actions::back)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (!ui.granted) item { ListRow("Allow calendar access", onClick = actions::allow) }
            if (ui.failed) item { Note("Couldn't read your calendars just now.") }
            else if (ui.calendars == null) item { Note("Loading") }
            calendars.groupBy { it.source to it.account }.forEach { (from, list) ->
                item(key = "s$from") { SectionLabel(listOf(from.first, from.second.takeIf { '@' in it }).filterNotNull().joinToString("  ·  ")) }
                items(list, key = { it.id }) { c ->
                    ListRow(
                        if (c.name == c.account) "Main calendar" else c.name,
                        detail = if (!c.synced) "Not kept on this phone. Turn on its sync in ${from.first}." else null,
                        color = if (c.shown && c.synced) Calm.Text else Calm.Quiet,
                        onClick = { actions.toggle(c) },
                        leading = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CheckBox(c.shown)
                                Swatch(c.color, Modifier.size(12.dp), off = !c.shown)
                            }
                        },
                    )
                }
            }
            if (ui.granted && ui.calendars != null && !ui.failed) {
                if (calendars.none { it.source == CalendarList.GOOGLE }) item {
                    SectionLabel("Google Calendar")
                    ListRow("Add your Google account", detail = "No Google calendar is on this phone yet.", onClick = actions::addAccount)
                }
                if (calendars.none { it.source == CalendarList.OUTLOOK }) item {
                    SectionLabel("Outlook")
                    if (ui.outlookInstalled) ListRow(
                        "Turn on Outlook's calendar",
                        detail = "Outlook isn't sharing its calendar with this phone. In Outlook, open Settings, your account, Calendar, then turn on Sync calendars.",
                        onClick = actions::openOutlook,
                    ) else Note("Outlook isn't on this phone.")
                }
            }
            item {
                SectionLabel("Kula")
                val on = CalendarColors.TODO !in ui.hidden
                if (ui.kulaConnected) ListRow(
                    "To-dos", detail = "On their day, or under No day in the list",
                    onClick = { actions.hide(if (on) ui.hidden + CalendarColors.TODO else ui.hidden - CalendarColors.TODO) },
                    leading = { CheckBox(on) },
                ) else ListRow("Connect your Kula folder", onClick = actions::connectKula)
            }
            val shown = ui.colors.map { it.color }.toSet()
            val colors = ui.colors + (ui.hidden - shown - CalendarColors.TODO).map { ColorUse(it, "None near today") }
            if (colors.isNotEmpty()) {
                item { SectionLabel("Colors") }
                items(colors, key = { "c${it.color}" }) { (color, about) ->
                    val off = color in ui.hidden
                    ListRow(
                        CalendarColors.name(color), detail = about, color = if (off) Calm.Quiet else Calm.Text,
                        onClick = { actions.hide(if (off) ui.hidden - color else ui.hidden + color) },
                        leading = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CheckBox(!off)
                                Swatch(color, Modifier.size(12.dp), off)
                            }
                        },
                    )
                }
                item { Note("Hiding a color or Kula's to-dos only changes the Calendar page. Hiding a calendar hides it on Home and in search too.") }
            }
        }
    }
}
