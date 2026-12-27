package com.rohan.calmports.days

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type

data class DaysUi(
    val on: Boolean,
    /** Newest first. Null while they are being read. */
    val days: List<Day>?,
    val usageGranted: Boolean = true,
    val calendarGranted: Boolean = true,
    val from: Sources? = null,
    val label: (String) -> String = { it },
)

interface DaysActions {
    fun back() {}
    fun toggle() {}
    fun allowUsage() {}
    fun allowCalendar() {}
    fun share() {}
    fun delete() {}
}

/** The saved days, and the switches for them. */
@Composable
fun DaysContent(ui: DaysUi, act: DaysActions, startOpen: Set<String> = emptySet()) {
    var opened by remember { mutableStateOf(startOpen) }
    var sure by remember { mutableStateOf(false) }
    val days = ui.days.orEmpty()
    Screen {
        Header("Your days", onBack = act::back) {
            if (days.isNotEmpty()) Action("Share", act::share, color = Calm.Quiet)
        }
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                CheckRow("Save my days", ui.on, act::toggle, detail = if (ui.on) "One suggestion a day, one question from 20:00" else "Off. Nothing is being saved")
                if (ui.on && !ui.usageGranted) ListRow("Allow Usage access", detail = "Without it, app time can't be saved", onClick = act::allowUsage)
                if (ui.on && !ui.calendarGranted) ListRow("Allow your calendar", detail = "Without it, there is little to suggest from", onClick = act::allowCalendar)
                Note(
                    "Kept on this phone until you delete it: which app was open and when, your calendar, the to-dos you ticked, and your answers. " +
                        "Never what was on screen, your messages or who you talked to. Money and password apps are not named.",
                )
                if (ui.on && ui.from?.exams != null) {
                    Note(if (ui.from.hidden) "Your exam calendar isn't shown in Calm ports, so exams can't be suggested. Turn it on in Settings, Calendar." else "Exams are taken from: ${ui.from.exams.sorted().joinToString(", ")}")
                }
                Rule()
                if (days.isNotEmpty()) Note("Tap a day for the time in every app.")
            }
            if (ui.days != null && days.isEmpty()) item { Note(if (ui.on) "Nothing saved yet." else "No days saved.") }
            items(days, key = { it.date }) { d ->
                val open = d.date in opened
                Column(
                    Modifier.fillMaxWidth().animateContentSize().clickable { opened = if (open) opened - d.date else opened + d.date }
                        .padding(horizontal = Space.Side, vertical = 12.dp),
                ) {
                    Text(DayLog.title(d.date), style = Type.Row, color = Calm.Text)
                    DayLog.lines(d, ui.label).forEach { Text(it, style = Type.Detail, color = Calm.Quiet, modifier = Modifier.padding(top = 2.dp)) }
                    if (open) {
                        val all = DayLog.totals(d).filter { it.second >= 60_000 }
                        if (all.isEmpty()) Text("No app time saved.", style = Type.Detail, color = Calm.Quiet, modifier = Modifier.padding(top = 10.dp))
                        all.forEach { (app, ms) ->
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(ui.label(app), style = Type.Detail, color = Calm.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(DayLog.length(ms), style = Type.Detail, color = Calm.Quiet)
                            }
                        }
                    }
                }
            }
            if (days.isNotEmpty()) item {
                Rule()
                ListRow(
                    if (sure) "Tap again to delete every day" else "Delete everything",
                    detail = if (sure) "This can't be undone" else null,
                    onClick = { if (sure) { sure = false; act.delete() } else sure = true },
                )
            }
        }
    }
}
