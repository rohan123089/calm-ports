package com.rohan.calmports.calendar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import java.time.LocalDate
import java.time.ZoneId

data class EventUi(
    val item: AgendaItem,
    val today: LocalDate,
    /** Null until it has been read, and for to-dos. */
    val details: EventDetails? = null,
    /** It was there when the list was read, and isn't any more. */
    val gone: Boolean = false,
    val failed: Boolean = false,
    val notice: String = "",
    /** The words of the memo a to-do came from. */
    val said: String = "",
)

interface EventActions {
    fun back() {}
    /** Shows it in the app it came from. */
    fun openSource() {}
    fun openInCalendar() {}
    fun openLink(url: String) {}
    fun openMap(place: String) {}
    fun tick() {}
    fun reschedule(newDue: String) {}
    /** The Kula note a to-do is written in. */
    fun openNote() {}
}

/** One event or to-do: what it says, where it came from, and a way to open it there. */
@Composable
fun EventContent(ui: EventUi, actions: EventActions) {
    val item = ui.details?.item ?: ui.item
    val todo = item.kind == Kind.Todo
    val (day, time) = EventWords.time(item, ZoneId.systemDefault(), ui.today)
    Screen {
        Header(if (todo) "To-do" else "Event", onBack = actions::back)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (ui.gone) Note("This event is no longer in your calendar.")
            if (ui.failed) Note("Couldn't read the rest of this event just now.")
            if (ui.notice.isNotEmpty()) Note(ui.notice)
            Row(Modifier.padding(horizontal = Space.Side, vertical = 12.dp).height(IntrinsicSize.Min)) {
                Swatch(item.color, Modifier.width(4.dp).fillMaxHeight())
                Spacer(Modifier.width(14.dp))
                SelectionContainer {
                    Column {
                        LinkText(item.title, style = Type.Title, color = Calm.Text)
                        Text(day, style = Type.Row, color = Calm.Text, modifier = Modifier.padding(top = 8.dp))
                        if (time.isNotEmpty()) Text(time, style = Type.Row, color = Calm.Text)
                        if (ui.details?.repeats == true) Text("Repeats", style = Type.Detail, color = Calm.Quiet)
                    }
                }
            }
            val place = item.location.takeUnless { it.startsWith("http") }.orEmpty()
            if (place.isNotEmpty()) Field("Where", place)
            ui.details?.let { d ->
                if (d.guests.isNotEmpty()) Field("Guests", d.guests.take(12).joinToString("\n") + if (d.guests.size > 12) "\nand ${d.guests.size - 12} more" else "")
                if (d.notes.isNotEmpty()) Field("Notes", d.notes)
            }
            if (ui.said.isNotEmpty()) Field("You said", ui.said)
            if (todo) Field("From", "Kula\n" + item.sourceRel.substringAfterLast('/').removeSuffix(".md"))
            else if (ui.details != null) Field("From", with(ui.details) { listOf(source.name, calendar, account).filter { it.isNotEmpty() }.distinct().joinToString("\n") })
            else if (item.source.isNotEmpty()) Field("From", item.source)
            Spacer(Modifier.height(16.dp))
        }
        Rule()
        if (todo) {
            ListRow("Mark done", onClick = actions::tick)
            MoveRow(ui.today, actions::reschedule)
            ListRow("Open its note", onClick = actions::openNote)
        } else if (!ui.gone) {
            ui.details?.links.orEmpty().forEach { link -> ListRow(link.label, onClick = { actions.openLink(link.url) }) }
            val place = item.location
            if (place.isNotEmpty() && !place.startsWith("http")) ListRow("Open in Maps", onClick = { actions.openMap(place) })
            val source = ui.details?.source
            if (source?.app != null) ListRow(if (source.showsEvent) "Open in ${source.name}" else "Open ${source.name}", onClick = actions::openSource)
            if (source != null && !source.showsEvent || ui.failed) ListRow("Open in your calendar app", onClick = actions::openInCalendar)
        }
    }
}

@Composable
private fun Field(label: String, words: String) {
    SectionLabel(label)
    SelectionContainer { LinkText(words, style = Type.Row, color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side)) }
}
