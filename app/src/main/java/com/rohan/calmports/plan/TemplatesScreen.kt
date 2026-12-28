package com.rohan.calmports.plan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.inbox.BtnStyle
import com.rohan.calmports.inbox.PillButton
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space

interface TemplatesActions {
    fun back() {}
    fun save(t: Template) {}
    fun delete(t: Template) {}
    /** Opens a new event with the template's name. False if there is no calendar app. */
    fun addEvent(t: Template): Boolean = true
}

/** Your templates. Set up once here; used from Home after that. */
@Composable
fun TemplatesContent(all: List<Template>, act: TemplatesActions, startWith: Template? = null) {
    var editing by remember { mutableStateOf(startWith) }
    var notice by remember { mutableStateOf("") }
    val open = editing
    if (open != null) {
        BackHandler { editing = null }
        Edit(open, all, onBack = { editing = null }, onSave = { act.save(it); notice = ""; editing = null }, onDelete = { act.delete(open); editing = null })
        return
    }
    Screen {
        Header("Templates", onBack = act::back)
        Rule()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Note("A few lines to fill in by voice, typing or picking to-dos. An event in your calendar with the same name opens it from Home.")
            if (notice.isNotEmpty()) Note(notice)
            all.forEach { t ->
                ListRow(t.name, detail = t.lines.joinToString(", "), trailing = "Change", onClick = { editing = t })
                Action(
                    "Put it in your calendar", { notice = if (act.addEvent(t)) "" else "No calendar app found." },
                    Modifier.padding(horizontal = Space.Side), color = Calm.Quiet,
                )
                Rule()
            }
            ListRow("New template", onClick = { editing = Template(System.currentTimeMillis(), "", emptyList()) })
        }
    }
}

@Composable
private fun Edit(t: Template, all: List<Template>, onBack: () -> Unit, onSave: (Template) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(t.name) }
    var lines by remember { mutableStateOf(t.lines + List((3 - t.lines.size).coerceAtLeast(0)) { "" }) }
    var keep by remember { mutableStateOf(t.keep) }
    var problem by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    val exists = all.any { it.id == t.id }
    val hints = listOf("Line 1, such as First", "Line 2, such as Then", "Line 3, such as Later")
    Screen {
        Header(if (exists) "Change template" else "New template", onBack = onBack)
        Rule()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            SectionLabel("Name")
            Input(name, { name = it; problem = "" }, "Such as Plan tomorrow", Modifier.padding(horizontal = Space.Side), underline = true)
            SectionLabel("Lines")
            lines.forEachIndexed { i, l ->
                Input(l, { v -> lines = lines.mapIndexed { k, old -> if (k == i) v else old }; problem = "" }, hints.getOrElse(i) { "Line ${i + 1}" }, Modifier.padding(horizontal = Space.Side), underline = true)
            }
            if (lines.size < Templates.MOST_LINES) Action("Add a line", { lines = lines + "" }, Modifier.padding(horizontal = Space.Side), color = Calm.Quiet)
            Note("The line names are the words it listens for.")
            SectionLabel("When saved")
            Keep.entries.forEach { k -> CheckRow(k.label, keep == k, { keep = k }, detail = k.detail) }
            if (exists) ListRow(if (sure) "Tap again to delete it" else "Delete", color = Calm.Quiet, onClick = { if (sure) onDelete() else sure = true })
        }
        Rule()
        if (problem.isNotEmpty()) Note(problem)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 8.dp),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton("Save", BtnStyle.Primary, onClick = {
                val made = Template(t.id, name.trim(), lines.map { it.trim() }.filter { it.isNotEmpty() }, keep)
                problem = Templates.problem(made, all)
                if (problem.isEmpty()) onSave(made)
            }, modifier = Modifier.heightIn(min = Space.Touch))
        }
    }
}
