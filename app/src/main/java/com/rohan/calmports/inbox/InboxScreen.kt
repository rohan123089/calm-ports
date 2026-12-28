package com.rohan.calmports.inbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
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
import com.rohan.calmports.agents.AgentActions
import com.rohan.calmports.agents.AgentsUi
import com.rohan.calmports.agents.JobLogic
import com.rohan.calmports.agents.agentJobs
import com.rohan.calmports.calendar.CalendarApp
import com.rohan.calmports.notify.MessageInbox
import com.rohan.calmports.notify.MessageListener
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.ui.rememberOpenLink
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
    /** Allowed, but Android isn't passing notifications on at the moment. */
    val outOfDate: Boolean = false,
    val appLabels: Map<String, String> = emptyMap(),
    val now: Long = System.currentTimeMillis(),
    val agents: AgentsUi = AgentsUi(),
    /** The Agents filter is on. */
    val showAgents: Boolean = false,
    val expandedJob: Long? = null,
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
    /** What you saved yourself. To read is on Home. */
    fun kulaInbox() {}
    fun allowAccess() {}
    fun showAgents(on: Boolean) {}
    fun expandJob(id: Long?) {}
}

/**
 * Messages, mail and missed calls in one list. [onOpen] opens the chat or app behind a row.
 * [tick] changes whenever the app comes back to the front.
 */
@Composable
fun InboxScreen(tick: Int, onKulaInbox: () -> Unit, agents: AgentsUi, agentActions: AgentActions, onOpen: (InboxItem) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs(context) }
    val vault = remember { Vault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val mirrored by MessageInbox.list.collectAsState()
    val heardVoicemail by MessageInbox.voicemail.collectAsState()
    val connected by MessageListener.connected.collectAsState()
    val needsAccess = remember(tick, connected) { context.packageName !in NotificationManagerCompat.getEnabledListenerPackages(context) }
    // Without access we can't know what is still waiting, so show none of it.
    val conversations = if (needsAccess) emptyList() else mirrored
    val voicemail = heardVoicemail && !needsAccess
    var flagged by remember { mutableStateOf(prefs.flagged()) }
    var sorting by remember { mutableStateOf(prefs.sorting()) }
    var cleared by remember { mutableStateOf(prefs.clearedCalls()) }
    var group by rememberSaveable { mutableStateOf(Group.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var showAgents by rememberSaveable { mutableStateOf(false) }
    var expandedJob by remember { mutableStateOf<Long?>(null) }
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
        needsAccess = needsAccess,
        outOfDate = !needsAccess && !connected,
        appLabels = all.map { it.packageName }.distinct().associateWith { appLabel(context, it) },
        now = now,
        agents = agents.copy(now = now),
        showAgents = showAgents,
        expandedJob = expandedJob,
    )

    fun saveFlags(v: List<InboxItem>) { flagged = v; prefs.saveFlagged(v) }
    fun unflag(thread: InboxThread) = saveFlags(flagged.filter { f -> thread.items.none { it.key == f.key } })

    InboxContent(ui, object : InboxActions {
        override fun group(g: Group) { group = g; showAgents = false }
        override fun showAgents(on: Boolean) { showAgents = on; notice = "" }
        override fun expandJob(id: Long?) { expandedJob = id }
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
        override fun kulaInbox() = onKulaInbox()
        override fun allowAccess() {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }, agentActions)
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

internal val CardBg = Color(0xFF0E0E0E)
private val ButtonBg = Color(0xFF171717)
internal val BorderSubtle = Color(0xFF2B2B2B)
private val MessageBody = Type.Detail.copy(fontSize = 16.sp, lineHeight = 22.sp, color = Calm.Text)

@Composable
fun InboxContent(ui: InboxUi, actions: InboxActions, agentActions: AgentActions = object : AgentActions {}) {
    val sections = ui.threads.groupBy { it.section }
    val waitingJobs = JobLogic.waitingForYou(ui.agents.jobs)
    Screen {
        Header("Inbox") { Action("Kula inbox", actions::kulaInbox, color = Calm.Quiet) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Group.values().forEach { g ->
                val selected = g == ui.group && !ui.showAgents
                PillButton(
                    label = g.name,
                    style = if (selected) BtnStyle.Secondary else BtnStyle.Ghost,
                    selected = selected,
                    compact = true,
                    onClick = { actions.group(g) },
                )
            }
            PillButton(
                label = if (waitingJobs > 0) "Agents $waitingJobs" else "Agents",
                style = if (ui.showAgents) BtnStyle.Secondary else BtnStyle.Ghost,
                selected = ui.showAgents,
                compact = true,
                onClick = { actions.showAgents(true) },
            )
        }
        Spacer(Modifier.height(6.dp))
        Rule()
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        LazyColumn(Modifier.fillMaxSize()) {
            if (ui.needsAccess) item(key = "access") {
                ListRow("Allow notification access", detail = "Needed to list messages and mail", onClick = actions::allowAccess)
            }
            if (ui.showAgents) {
                agentJobs(ui.agents, ui.expandedJob, actions::expandJob, agentActions)
                return@LazyColumn
            }
            if (waitingJobs > 0 && ui.group == Group.All) item(key = "agents-need-you") {
                ListRow(if (waitingJobs == 1) "1 agent job needs you" else "$waitingJobs agent jobs need you", trailing = "Show", onClick = { actions.showAgents(true) })
                Rule()
            }
            if (ui.voicemail) item(key = "voicemail") { Note("You have a voicemail.") }
            if (ui.outOfDate) item(key = "reconnecting") { Note("Reconnecting to your notifications. This may be out of date.") }
            else if (ui.threads.isEmpty() && !ui.needsAccess) item(key = "empty") {
                ListRow(if (ui.group == Group.All) "Nothing waiting." else "Nothing waiting in ${ui.group.name}.", color = Calm.Quiet)
            }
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

internal enum class BtnStyle { Primary, Secondary, Ghost, Chip }

@Composable
internal fun PillButton(
    label: String,
    style: BtnStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val shape = if (compact) RoundedCornerShape(50) else RoundedCornerShape(10.dp)
    val bg = when {
        style == BtnStyle.Primary && enabled -> Calm.Text
        style == BtnStyle.Secondary -> ButtonBg
        style == BtnStyle.Chip && selected -> ButtonBg
        else -> Color.Transparent
    }
    val borderColor = when {
        style == BtnStyle.Primary -> Color.Transparent
        style == BtnStyle.Secondary && selected -> Calm.Text
        style == BtnStyle.Secondary -> BorderSubtle
        style == BtnStyle.Chip && selected -> Calm.Text
        style == BtnStyle.Chip -> BorderSubtle
        else -> Color.Transparent
    }
    val fg = when {
        style == BtnStyle.Primary && enabled -> Calm.Black
        style == BtnStyle.Primary -> Calm.Quiet
        style == BtnStyle.Secondary -> Calm.Text
        style == BtnStyle.Chip && selected -> Calm.Text
        style == BtnStyle.Chip -> Calm.Quiet
        selected -> Calm.Text
        else -> Calm.Quiet
    }
    val hPad = if (compact) 14.dp else 16.dp
    val vPad = if (compact) 7.dp else 10.dp
    val minH = if (compact) 34.dp else 40.dp
    Box(
        modifier
            .heightIn(min = minH)
            .clip(shape)
            .background(bg)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = hPad, vertical = vPad),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = Type.Detail.copy(
                fontWeight = if (style == BtnStyle.Primary || selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
    // Avoid repeating "Called 3 times" + "Missed call 3" on two lines.
    val hasCallReason = thread.reason.startsWith("Called", ignoreCase = true)
    val sourceParts = thread.items.map { item ->
        val base = InboxLogic.sourceLabel(item.kind, label(item))
        if (item.kind == SourceKind.Call && hasCallReason) base
        else base + if (item.count > 1) " ${item.count}" else ""
    }
    val meta = (
        listOfNotNull(thread.reason.takeIf { it.isNotEmpty() }) +
            sourceParts +
            listOfNotNull(
                if (flagged) "Flagged" else null,
                if (thread.links.isNotEmpty()) "link" else null,
                if (group != Group.All) group.name else null,
                sorting.snoozedUntil[key]?.takeIf { thread.section == Section.Later }?.let { "back ${timeLabel(it, ui.now)}" },
            )
        ).joinToString(" \u00B7 ")
    val dim = thread.section == Section.Quiet || thread.items.all { it.gone }
    Column(Modifier.fillMaxWidth()) {
        ListRow(
            thread.who,
            detail = meta,
            trailing = timeLabel(thread.at, ui.now),
            color = if (dim) Calm.Quiet else Calm.Text,
            onClick = { actions.expand(if (open) null else thread.id) },
        )
        if (!open) {
            Rule()
            return@Column
        }

        // Framed card clearly separates this expanded conversation from neighboring rows.
        val shape = RoundedCornerShape(14.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(shape)
                .background(CardBg)
                .border(1.dp, BorderSubtle, shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Message body (smaller than the sender header so hierarchy reads immediately).
            val bareUrls = thread.links.toSet()
            val lines = thread.items.flatMap { it.lines }
            if (lines.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lines.forEach { line ->
                        val isBareUrl = line.trim() in bareUrls
                        if (!isBareUrl) {
                            LinkText(line, style = MessageBody, color = Calm.Text)
                        }
                    }
                }
            }
            if (thread.items.all { it.gone }) {
                Text("The notification is gone. Open the app to read it.", style = Type.Detail, color = Calm.Quiet)
            }

            // Link pills (replaces duplicate raw URL + look-alike text link).
            if (thread.links.isNotEmpty()) {
                val openLink = rememberOpenLink()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    thread.links.forEach { url ->
                        PillButton("Open ${ReadList.shortUrl(url)}", BtnStyle.Secondary, compact = true, onClick = { openLink(url) })
                        PillButton("Save", BtnStyle.Chip, compact = true, onClick = { actions.saveLink(url) })
                    }
                }
            }

            // Reply box + clearly differentiated Send button.
            val written = thread.items.filter { it.kind != SourceKind.Call && !it.gone }
            val replyTo = written.firstOrNull { actions.canReply(it) }
            if (replyTo != null) {
                var text by remember(thread.id) { mutableStateOf("") }
                var status by remember(thread.id) { mutableStateOf("") }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val inputShape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(inputShape)
                            .background(Calm.Black)
                            .border(1.dp, BorderSubtle, inputShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                "Reply on ${label(replyTo)}",
                                style = Type.Detail,
                                color = Calm.Quiet,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it; status = "" },
                            textStyle = Type.Detail.copy(color = Calm.Text),
                            cursorBrush = SolidColor(Calm.Text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    PillButton(
                        label = "Send",
                        style = BtnStyle.Primary,
                        enabled = text.isNotBlank(),
                        onClick = {
                            val (message, sent) = actions.reply(replyTo, text)
                            status = message
                            if (sent) text = ""
                        },
                    )
                }
                if (status.isNotEmpty()) Text(status, style = Type.Detail, color = Calm.Quiet)
            } else if (written.isNotEmpty()) {
                Text("No quick reply for this one.", style = Type.Detail, color = Calm.Quiet)
            }

            // Primary action bar: one clear primary button, two quiet choices, and More toggle.
            var choosingLater by remember(thread.id) { mutableStateOf(false) }
            var showMore by remember(thread.id) { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val ways = thread.items.distinctBy { if (it.kind == SourceKind.Call) "call" else it.packageName }
                ways.forEach { item ->
                    val word = when {
                        item.kind == SourceKind.Call -> "Call back"
                        ways.size > 1 -> "Open ${label(item)}"
                        else -> "Open"
                    }
                    PillButton(word, BtnStyle.Primary, onClick = { actions.open(item) })
                }
                if (thread.section == Section.Later) {
                    PillButton("Restore", BtnStyle.Secondary, onClick = {
                        actions.sort(sorting.copy(snoozedUntil = sorting.snoozedUntil - key))
                    })
                } else {
                    PillButton("Later", BtnStyle.Secondary, selected = choosingLater, onClick = {
                        choosingLater = !choosingLater
                        if (choosingLater) showMore = false
                    })
                }
                PillButton("Clear", BtnStyle.Ghost, onClick = { actions.clear(listOf(thread)) })
                Spacer(Modifier.width(2.dp))
                PillButton(if (showMore) "Less" else "More", BtnStyle.Ghost, selected = showMore, onClick = {
                    showMore = !showMore
                    if (showMore) choosingLater = false
                })
            }

            if (choosingLater && thread.section != Section.Later) {
                Rule()
                Text("REMIND LATER", style = Type.Label, color = Calm.Quiet)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InboxLogic.snoozes(ui.now).forEach { snooze ->
                        PillButton(snooze.label, BtnStyle.Chip, compact = true, onClick = {
                            actions.sort(sorting.copy(snoozedUntil = sorting.snoozedUntil + (key to snooze.until)))
                        })
                    }
                }
            }

            if (showMore) {
                Rule()
                Text("SAVE TO", style = Type.Label, color = Calm.Quiet)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("To read", BtnStyle.Chip, compact = true, onClick = { actions.addToRead(thread) })
                    PillButton("Calendar", BtnStyle.Chip, compact = true, onClick = { actions.addToCalendar(thread) })
                    PillButton("Kula", BtnStyle.Chip, compact = true, onClick = { actions.saveToKula(thread) })
                }
                Text("ORGANIZE", style = Type.Label, color = Calm.Quiet)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val important = key in sorting.important
                    val quiet = key in sorting.quiet
                    PillButton(
                        if (flagged) "Flagged" else "Flag",
                        BtnStyle.Chip,
                        selected = flagged,
                        compact = true,
                        onClick = { actions.flag(thread) },
                    )
                    PillButton(
                        "Important",
                        BtnStyle.Chip,
                        selected = important,
                        compact = true,
                        onClick = {
                            actions.sort(
                                sorting.copy(
                                    important = if (important) sorting.important - key else sorting.important + key,
                                    quiet = sorting.quiet - key,
                                ),
                            )
                        },
                    )
                    PillButton(
                        "Quiet",
                        BtnStyle.Chip,
                        selected = quiet,
                        compact = true,
                        onClick = {
                            actions.sort(
                                sorting.copy(
                                    quiet = if (quiet) sorting.quiet - key else sorting.quiet + key,
                                    important = sorting.important - key,
                                ),
                            )
                        },
                    )
                    listOf(Group.Work, Group.Personal).forEach { g ->
                        val active = g == group
                        PillButton(
                            g.name,
                            BtnStyle.Chip,
                            selected = active,
                            compact = true,
                            onClick = {
                                actions.sort(sorting.copy(groups = if (active) sorting.groups - key else sorting.groups + (key to g)))
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Rule()
    }
}
