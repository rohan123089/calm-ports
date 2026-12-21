package com.rohan.calmports.inbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.rohan.calmports.notify.MessageInbox
import com.rohan.calmports.notify.MessageListener
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the inbox screen draws. */
data class InboxUi(
    val sections: Sections,
    val flagged: Set<String> = emptySet(),
    val group: Group = Group.All,
    val assignments: Map<String, Group> = emptyMap(),
    val expanded: String? = null,
    val quietOpen: Boolean = false,
    val voicemail: Boolean = false,
    val needsAccess: Boolean = false,
    val appLabels: Map<String, String> = emptyMap(),
    val now: Long = System.currentTimeMillis(),
)

interface InboxActions {
    fun group(g: Group) {}
    fun expand(key: String?) {}
    fun quiet() {}
    fun flag(item: InboxItem) {}
    fun assign(item: InboxItem, g: Group) {}
    fun open(item: InboxItem) {}
    fun clear(item: InboxItem) {}
    fun canReply(item: InboxItem): Boolean = false
    /** Returns the line to show under the reply box, and whether the text was sent. */
    fun reply(item: InboxItem, text: String): Pair<String, Boolean> = "" to false
    fun allowAccess() {}
}

/**
 * Messages, mail and missed calls in one list. [onOpen] opens the chat or app behind a row.
 * [tick] changes whenever the app comes back to the front.
 */
@Composable
fun InboxScreen(tick: Int, onOpen: (InboxItem) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs(context) }
    val conversations by MessageInbox.list.collectAsState()
    val voicemail by MessageInbox.voicemail.collectAsState()
    var flagged by remember { mutableStateOf(prefs.flagged()) }
    var assignments by remember { mutableStateOf(prefs.groups()) }
    var cleared by remember { mutableStateOf(prefs.clearedCalls()) }
    var group by rememberSaveable { mutableStateOf(Group.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var quietOpen by rememberSaveable { mutableStateOf(false) }
    var calls by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    LaunchedEffect(tick) { calls = CallReader.missed(context) }

    val flaggedKeys = flagged.map { it.key }.toSet()
    val all = InboxLogic.merge(conversations, calls, flagged, cleared)
    val ui = InboxUi(
        sections = InboxLogic.sections(all, flaggedKeys, group, assignments),
        flagged = flaggedKeys,
        group = group,
        assignments = assignments,
        expanded = expanded,
        quietOpen = quietOpen,
        voicemail = voicemail,
        needsAccess = remember(tick) { context.packageName !in NotificationManagerCompat.getEnabledListenerPackages(context) },
        appLabels = all.map { it.packageName }.distinct().associateWith { appLabel(context, it) },
    )

    InboxContent(ui, object : InboxActions {
        override fun group(g: Group) { group = g }
        override fun expand(key: String?) { expanded = key }
        override fun quiet() { quietOpen = !quietOpen }
        override fun flag(item: InboxItem) {
            flagged = if (item.key in flaggedKeys) flagged.filter { it.key != item.key }
            else flagged + item.copy(lines = emptyList(), sbnKeys = emptySet())
            prefs.saveFlagged(flagged)
        }
        override fun assign(item: InboxItem, g: Group) {
            val k = InboxLogic.senderKey(item.who)
            assignments = if (g == Group.All) assignments - k else assignments + (k to g)
            prefs.saveGroups(assignments)
        }
        override fun open(item: InboxItem) = onOpen(item)
        override fun clear(item: InboxItem) {
            if (item.kind == SourceKind.Call) {
                prefs.clearCall(item.key, item.at)
                cleared = prefs.clearedCalls()
            } else {
                MessageListener.dismiss(item.sbnKeys)
                ReplyStore.forget(item.key)
            }
            if (item.key in flaggedKeys) flag(item)
            expanded = null
        }
        override fun canReply(item: InboxItem) = !item.gone && item.kind != SourceKind.Call && ReplyStore.canReply(item.key)
        override fun reply(item: InboxItem, text: String): Pair<String, Boolean> {
            val r = ReplyStore.reply(item.key, text)
            return ReplyStore.message(r) to (r == ReplyResult.Sent)
        }
        override fun allowAccess() {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    })
}

private fun appLabel(context: Context, packageName: String): String = runCatching {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)

/** Opens the phone app: on the number that was missed if there is one. Never dials by itself. */
fun dial(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (number.isNotEmpty()) intent.data = Uri.fromParts("tel", number, null)
    runCatching { context.startActivity(intent) }
}

/** "14:10" today, "Tue" this week, "3 Dec" before that. */
fun timeLabel(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (at <= 0) return ""
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val pattern = when {
        then.toLocalDate() == today -> "HH:mm"
        then.toLocalDate() > today.minusDays(7) -> "EEE"
        else -> "d MMM"
    }
    return then.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

@Composable
fun InboxContent(ui: InboxUi, actions: InboxActions) {
    Screen {
        Header("Inbox")
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Group.values().forEach { g ->
                Action(g.name, { actions.group(g) }, color = if (g == ui.group) Calm.Text else Calm.Quiet)
            }
        }
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (ui.needsAccess) item(key = "access") {
                ListRow("Allow notification access", detail = "Needed to list messages and mail", onClick = actions::allowAccess)
            }
            if (ui.voicemail) item(key = "voicemail") { Note("You have a voicemail.") }
            if (ui.sections.main.isEmpty() && !ui.needsAccess) item(key = "empty") { ListRow("Nothing waiting.", color = Calm.Quiet) }
            items(ui.sections.main, key = { it.key }) { InboxRow(it, ui, actions) }
            if (ui.sections.quiet.isNotEmpty()) {
                item(key = "quiet") {
                    Rule()
                    ListRow(
                        "Quiet (${ui.sections.quiet.size})",
                        color = Calm.Quiet,
                        trailing = if (ui.quietOpen) "Hide" else "Show",
                        onClick = actions::quiet,
                    )
                }
                if (ui.quietOpen) items(ui.sections.quiet, key = { it.key }) { InboxRow(it, ui, actions) }
            }
        }
    }
}

@Composable
private fun InboxRow(item: InboxItem, ui: InboxUi, actions: InboxActions) {
    val open = ui.expanded == item.key
    val flagged = item.key in ui.flagged
    val group = ui.assignments[InboxLogic.senderKey(item.who)] ?: Group.All
    val detail = listOfNotNull(
        InboxLogic.sourceLabel(item.kind, ui.appLabels[item.packageName] ?: item.packageName),
        if (item.count > 1) "${item.count}" else null,
        if (group != Group.All) group.name else null,
        if (flagged) "Flagged" else null,
    ).joinToString("  ·  ")
    Column(Modifier.fillMaxWidth()) {
        ListRow(
            item.who,
            detail = detail,
            trailing = timeLabel(item.at, ui.now),
            color = if (item.quiet || item.gone) Calm.Quiet else Calm.Text,
            onClick = { actions.expand(if (open) null else item.key) },
        )
        if (!open) return@Column
        item.lines.forEach { line ->
            Text(line, style = Type.Row, color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side, vertical = 4.dp))
        }
        if (item.gone) Note("The notification is gone. Open the app to read it.")
        if (item.kind != SourceKind.Call && !item.gone) {
            if (actions.canReply(item)) {
                var text by remember(item.key) { mutableStateOf("") }
                var status by remember(item.key) { mutableStateOf("") }
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Input(text, { text = it }, "Reply", Modifier.weight(1f), singleLine = false)
                    Action("Send", {
                        val (message, sent) = actions.reply(item, text)
                        status = message
                        if (sent) text = ""
                    })
                }
                if (status.isNotEmpty()) Note(status)
            } else {
                Note("No quick reply for this one.")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Action(if (item.kind == SourceKind.Call) "Call back" else "Open", { actions.open(item) })
            Action(if (flagged) "Unflag" else "Flag", { actions.flag(item) })
            Action("Clear", { actions.clear(item) })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            listOf(Group.Work, Group.Personal).forEach { g ->
                Action(
                    if (g == group) "In ${g.name}" else "Add to ${g.name}",
                    { actions.assign(item, if (g == group) Group.All else g) },
                    color = if (g == group) Calm.Text else Calm.Quiet,
                    style = Type.Detail,
                )
            }
        }
        Rule()
    }
}
