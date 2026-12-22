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
import com.rohan.calmports.calendar.CalendarApp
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import com.rohan.calmports.read.ReadList
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the inbox screen draws. */
data class InboxUi(
    val threads: List<InboxThread>,
    val sorting: Sorting = Sorting(),
    val group: Group = Group.All,
    val expanded: String? = null,
    val unfolded: Set<Section> = emptySet(),
    val notice: String = "",
    val voicemail: Boolean = false,
    val needsAccess: Boolean = false,
    val appLabels: Map<String, String> = emptyMap(),
    val now: Long = System.currentTimeMillis(),
)

interface InboxActions {
    fun group(g: Group) {}
    fun expand(id: String?) {}
    fun unfold(section: Section) {}
    /** Keeps the thread listed until unflagged, or lets it go again. */
    fun flag(thread: InboxThread) {}
    fun sort(change: Sorting) {}
    fun open(item: InboxItem) {}
    fun clear(threads: List<InboxThread>) {}
    fun canReply(item: InboxItem): Boolean = false
    /** Returns the line to show under the reply box, and whether the text was sent. */
    fun reply(item: InboxItem, text: String): Pair<String, Boolean> = "" to false
    fun saveLink(url: String) {}
    fun saveToKula(thread: InboxThread) {}
    fun addToRead(thread: InboxThread) {}
    fun addToCalendar(thread: InboxThread) {}
    fun toRead() {}
    fun allowAccess() {}
}

/**
 * Messages, mail and missed calls in one list. [onOpen] opens the chat or app behind a row.
 * [tick] changes whenever the app comes back to the front.
 */
@Composable
fun InboxScreen(tick: Int, onToRead: () -> Unit, onOpen: (InboxItem) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs(context) }
    val vault = remember { Vault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val conversations by MessageInbox.list.collectAsState()
    val voicemail by MessageInbox.voicemail.collectAsState()
    var flagged by remember { mutableStateOf(prefs.flagged()) }
    var sorting by remember { mutableStateOf(prefs.sorting()) }
    var cleared by remember { mutableStateOf(prefs.clearedCalls()) }
    var group by rememberSaveable { mutableStateOf(Group.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var unfolded by remember { mutableStateOf(emptySet<Section>()) }
    var notice by remember { mutableStateOf("") }
    var calls by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tick) {
        flagged = prefs.flagged()
        sorting = prefs.sorting()
        cleared = prefs.clearedCalls()
        while (true) {
            calls = withContext(Dispatchers.IO) {
                MessageListener.syncOrRebind(context)
                CallReader.missed(context)
            }
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    val all = InboxLogic.merge(conversations, calls, flagged, cleared)
    val current = sorting.copy(flagged = flagged.map { it.key }.toSet())
    val ui = InboxUi(
        threads = InboxLogic.organize(all, current, group, now),
        sorting = current,
        group = group,
        expanded = expanded,
        unfolded = unfolded,
        notice = notice,
        voicemail = voicemail,
        needsAccess = remember(tick) { context.packageName !in NotificationManagerCompat.getEnabledListenerPackages(context) },
        appLabels = all.map { it.packageName }.distinct().associateWith { appLabel(context, it) },
        now = now,
    )

    fun saveFlags(v: List<InboxItem>) { flagged = v; prefs.saveFlagged(v) }
    fun unflag(thread: InboxThread) = saveFlags(flagged.filter { f -> thread.items.none { it.key == f.key } })

    InboxContent(ui, object : InboxActions {
        override fun group(g: Group) { group = g }
        override fun expand(id: String?) { expanded = id; notice = "" }
        override fun unfold(section: Section) { unfolded = if (section in unfolded) unfolded - section else unfolded + section }
        override fun flag(thread: InboxThread) {
            if (thread.items.any { it.key in current.flagged }) unflag(thread)
            else saveFlags(flagged + thread.items.map { it.copy(lines = emptyList(), links = emptyList(), sbnKeys = emptySet()) })
        }
        override fun sort(change: Sorting) { sorting = change; prefs.saveSorting(change) }
        override fun open(item: InboxItem) = onOpen(item)
        override fun clear(threads: List<InboxThread>) {
            threads.forEach { t ->
                t.items.forEach { item ->
                    if (item.kind == SourceKind.Call) {
                        prefs.clearCall(item.key, item.at)
                    } else {
                        MessageListener.dismiss(item.sbnKeys)
                        ReplyStore.forget(item.key)
                    }
                }
                unflag(t)
                sort(sorting.copy(snoozedUntil = sorting.snoozedUntil - InboxLogic.senderKey(t.who)))
            }
            cleared = prefs.clearedCalls()
            expanded = null
        }
        override fun canReply(item: InboxItem) = !item.gone && item.kind != SourceKind.Call && ReplyStore.canReply(item.key)
        override fun reply(item: InboxItem, text: String): Pair<String, Boolean> {
            val r = ReplyStore.reply(item.key, text)
            return ReplyStore.message(r) to (r == ReplyResult.Sent)
        }
        override fun saveLink(url: String) = saveRead(url)
        override fun addToRead(thread: InboxThread) =
            saveRead(thread.links.firstOrNull().orEmpty(), InboxLogic.headline(thread))
        override fun addToCalendar(thread: InboxThread) {
            val opened = CalendarApp.newEvent(context, InboxLogic.headline(thread), InboxLogic.eventNotes(thread))
            notice = if (opened) "" else "No calendar app could open a new event."
        }
        private fun saveRead(text: String, subject: String = "") {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { vault.addToRead(text, subject) }.getOrDefault(false) }
                notice = if (ok) "Added to To read." else "Could not save. Choose your Kula folder in Setup."
            }
        }
        override fun saveToKula(thread: InboxThread) {
            val apps = thread.items.joinToString { InboxLogic.sourceLabel(it.kind, appLabel(context, it.packageName)) }
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        vault.addCaptureResult("Follow up: ${thread.who} ($apps)", source = "calm-ports-inbox")
                    }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                }
                notice = when (result) {
                    SaveResult.Saved -> "Saved to Kula: follow up with ${thread.who}."
                    SaveResult.NoVault -> "Choose your Kula folder in Setup first."
                    SaveResult.PermissionLost -> "Kula folder permission was lost. Choose it again in Setup."
                    SaveResult.Conflict, is SaveResult.IoError -> "Could not save to Kula."
                }
            }
        }
        override fun toRead() = onToRead()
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
    val sections = ui.threads.groupBy { it.section }
    Screen {
        Header("Inbox") { Action("To read", actions::toRead, color = Calm.Quiet) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Group.values().forEach { g ->
                Action(g.name, { actions.group(g) }, color = if (g == ui.group) Calm.Text else Calm.Quiet, align = Alignment.Center)
            }
        }
        Rule()
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        LazyColumn(Modifier.fillMaxSize()) {
            if (ui.needsAccess) item(key = "access") {
                ListRow("Allow notification access", detail = "Needed to list messages and mail", onClick = actions::allowAccess)
            }
            if (ui.voicemail) item(key = "voicemail") { Note("You have a voicemail.") }
            if (ui.threads.isEmpty() && !ui.needsAccess) item(key = "empty") { ListRow("Nothing waiting.", color = Calm.Quiet) }
            Section.values().forEach { section ->
                val list = sections[section] ?: return@forEach
                val shown = !section.folds || section in ui.unfolded
                item(key = "section|${section.name}") {
                    if (section.folds) {
                        Rule()
                        ListRow(
                            "${section.title} (${list.size})",
                            color = Calm.Quiet,
                            trailing = if (shown) "Hide" else "Show",
                            onClick = { actions.unfold(section) },
                        )
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            SectionLabel(section.title, Modifier.weight(1f))
                            if (section == Section.Updates) {
                                Action(
                                    "Clear all", { actions.clear(list) }, Modifier.padding(end = Space.Side),
                                    color = Calm.Quiet, style = Type.Detail,
                                )
                            }
                        }
                    }
                }
                if (shown) items(list, key = { "thread|${it.id}" }) { ThreadRow(it, ui, actions) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadRow(thread: InboxThread, ui: InboxUi, actions: InboxActions) {
    val open = ui.expanded == thread.id
    val sorting = ui.sorting
    val key = InboxLogic.senderKey(thread.who)
    val flagged = thread.items.any { it.key in sorting.flagged }
    val group = sorting.groups[key] ?: Group.All
    fun label(item: InboxItem) = ui.appLabels[item.packageName] ?: item.packageName
    val detail = (
        thread.items.map { item ->
            InboxLogic.sourceLabel(item.kind, label(item)) + if (item.count > 1) " ${item.count}" else ""
        } + listOfNotNull(
            if (thread.links.isNotEmpty()) "link" else null,
            if (group != Group.All) group.name else null,
            sorting.snoozedUntil[key]?.takeIf { thread.section == Section.Later }?.let { "back ${timeLabel(it, ui.now)}" },
        )
        ).joinToString("  ·  ")
    val dim = thread.section == Section.Quiet || thread.items.all { it.gone }
    Column(Modifier.fillMaxWidth()) {
        ListRow(
            thread.who,
            detail = listOf(thread.reason, detail).filter { it.isNotEmpty() }.joinToString("\n"),
            trailing = timeLabel(thread.at, ui.now),
            color = if (dim) Calm.Quiet else Calm.Text,
            onClick = { actions.expand(if (open) null else thread.id) },
        )
        if (!open) return@Column
        Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp)) {
            thread.items.flatMap { it.lines }.forEach { line ->
                Text(line, style = Type.Row, color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side, vertical = 4.dp))
            }
            if (thread.items.all { it.gone }) Note("The notification is gone. Open the app to read it.")
            val written = thread.items.filter { it.kind != SourceKind.Call && !it.gone }
            val replyTo = written.firstOrNull { actions.canReply(it) }
            if (replyTo != null) {
                var text by remember(thread.id) { mutableStateOf("") }
                var status by remember(thread.id) { mutableStateOf("") }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Input(text, { text = it }, "Reply on ${label(replyTo)}", Modifier.weight(1f), singleLine = false, underline = true)
                    Action("Send", {
                        val (message, sent) = actions.reply(replyTo, text)
                        status = message
                        if (sent) text = ""
                    }, align = Alignment.Center)
                }
                if (status.isNotEmpty()) Note(status)
            } else if (written.isNotEmpty()) {
                Note("No quick reply for this one.")
            }
            thread.links.forEach { url ->
                Action(
                    "Read later: ${ReadList.shortUrl(url)}", { actions.saveLink(url) },
                    Modifier.padding(horizontal = Space.Side), style = Type.Detail,
                )
            }
        }
        val rows = Modifier.fillMaxWidth().padding(horizontal = Space.Side)
        val gap = Arrangement.spacedBy(20.dp)
        var choosingLater by remember(thread.id) { mutableStateOf(false) }
        Rule()
        // Primary actions: short words so they fit cleanly on one row without orphan wraps.
        FlowRow(rows, horizontalArrangement = gap) {
            val ways = thread.items.distinctBy { if (it.kind == SourceKind.Call) "call" else it.packageName }
            ways.forEach { item ->
                val word = when {
                    item.kind == SourceKind.Call -> "Call back"
                    ways.size > 1 -> "Open ${label(item)}"
                    else -> "Open"
                }
                Action(word, { actions.open(item) })
            }
            Action(if (flagged) "Unflag" else "Flag", { actions.flag(thread) })
            if (thread.section == Section.Later) {
                Action("Bring back", { actions.sort(sorting.copy(snoozedUntil = sorting.snoozedUntil - key)) })
            } else {
                Action("Later", { choosingLater = !choosingLater })
            }
            Action("Clear", { actions.clear(listOf(thread)) })
        }
        if (choosingLater && thread.section != Section.Later) FlowRow(rows, horizontalArrangement = gap) {
            InboxLogic.snoozes(ui.now).forEach { snooze ->
                Action(snooze.label, { actions.sort(sorting.copy(snoozedUntil = sorting.snoozedUntil + (key to snooze.until))) }, style = Type.Detail)
            }
        }
        // Secondary actions: saving elsewhere.
        FlowRow(rows, horizontalArrangement = gap) {
            Action("To read", { actions.addToRead(thread) }, color = Calm.Quiet, style = Type.Detail)
            Action("Calendar", { actions.addToCalendar(thread) }, color = Calm.Quiet, style = Type.Detail)
            Action("Save to Kula", { actions.saveToKula(thread) }, color = Calm.Quiet, style = Type.Detail)
        }
        // Sorting & group tags: compact labels so all four sit on one balanced line.
        FlowRow(rows, horizontalArrangement = gap) {
            val important = key in sorting.important
            val quiet = key in sorting.quiet
            @Composable
            fun choice(word: String, on: Boolean, change: Sorting) =
                Action(word, { actions.sort(change) }, color = if (on) Calm.Text else Calm.Quiet, style = Type.Detail)
            choice(
                if (important) "Important \u2713" else "Important", important,
                sorting.copy(important = if (important) sorting.important - key else sorting.important + key, quiet = sorting.quiet - key),
            )
            choice(
                if (quiet) "Quiet \u2713" else "Quiet", quiet,
                sorting.copy(quiet = if (quiet) sorting.quiet - key else sorting.quiet + key, important = sorting.important - key),
            )
            listOf(Group.Work, Group.Personal).forEach { g ->
                choice(
                    if (g == group) "${g.name} \u2713" else g.name, g == group,
                    sorting.copy(groups = if (g == group) sorting.groups - key else sorting.groups + (key to g)),
                )
            }
        }
        Rule()
    }
}
