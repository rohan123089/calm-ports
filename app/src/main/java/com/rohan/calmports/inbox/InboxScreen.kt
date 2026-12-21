package com.rohan.calmports.inbox

import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.read.ReadList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.notify.MessageInbox
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ui.Calm

/** One place for messages, email and missed calls, sorted by who is waiting on you. */
@Composable
fun InboxScreen(onClose: () -> Unit, onOpenApp: (packageName: String) -> Unit, onToRead: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs(context) }
    val vault = remember { Vault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val conversations by MessageInbox.list.collectAsState()
    val voicemail by MessageInbox.voicemail.collectAsState()
    var sorting by remember { mutableStateOf(prefs.load()) }
    var dismissed by remember { mutableStateOf(prefs.dismissedCalls()) }
    var group by remember { mutableStateOf(Group.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf(setOf<Section>()) }
    var calls by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    var granted by remember { mutableStateOf(CallReader.hasPermission(context)) }
    var notice by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    BackHandler(onBack = onClose)
    LaunchedEffect(granted) {
        calls = if (granted) withContext(Dispatchers.IO) { CallReader.missed(context) } else emptyList()
    }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }

    val items = InboxLogic.merge(conversations, InboxLogic.undismissed(calls, dismissed))
    val threads = InboxLogic.organize(items, sorting, group, now)
    val sections = threads.groupBy { it.section }

    fun sort(change: Sorting) { sorting = change; prefs.save(change) }

    fun clear(list: List<Thread>) {
        val cleared = dismissed.toMutableMap()
        var next = sorting
        list.forEach { t ->
            t.items.forEach { i ->
                if (i.kind == SourceKind.Call) cleared[InboxLogic.senderKey(i.who)] = i.at
                else { MessageInbox.clear(i.key); ReplyStore.forget(i.key) }
            }
            next = next.copy(snoozedUntil = next.snoozedUntil - InboxLogic.senderKey(t.who))
        }
        dismissed = cleared
        prefs.saveDismissedCalls(cleared)
        sort(next)
        expanded = null
    }

    fun saveLink(url: String) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { vault.addToRead(url) }
            notice = if (ok) "Added to To read." else "Could not save. Choose your Kula folder in To read."
        }
    }

    Column(Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Back", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onClose))
            Text("Inbox", color = Calm.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("To read", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onToRead))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Group.values().forEach { g ->
                Text(
                    g.name,
                    color = if (g == group) Calm.Text else Calm.Quiet,
                    fontSize = 16.sp,
                    fontWeight = if (g == group) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clickable { group = g },
                )
            }
        }
        HorizontalDivider(color = Calm.Line)
        if (notice.isNotEmpty()) Note(notice)
        LazyColumn(Modifier.fillMaxSize()) {
            if (voicemail) item(key = "voicemail") { Note("You have a voicemail.") }
            if (!granted) item(key = "calls-permission") {
                Note("Show missed calls") { launcher.launch(CallReader.PERMISSION) }
            }
            if (threads.isEmpty()) item(key = "empty") {
                Text("Nothing waiting.", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.padding(20.dp))
            }
            Section.values().forEach { section ->
                val list = sections[section] ?: return@forEach
                val folds = section == Section.Updates || section == Section.Later
                val shown = !folds || section in open
                item(key = "section-" + section.name) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = folds) { open = if (section in open) open - section else open + section }
                            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            section.title.uppercase() + "  " + list.size + if (folds && !shown) "  \u00B7  show" else "",
                            color = Calm.Quiet, fontSize = 12.sp, modifier = Modifier.weight(1f),
                        )
                        if (section == Section.Updates && shown) {
                            Text("Clear all", color = Calm.Quiet, fontSize = 12.sp, modifier = Modifier.clickable { clear(list) })
                        }
                    }
                }
                if (shown) items(list, key = { "thread|" + it.id }) { thread ->
                    ThreadRow(
                        thread = thread,
                        sorting = sorting,
                        now = now,
                        expanded = expanded == thread.id,
                        onToggle = { expanded = if (expanded == thread.id) null else thread.id; notice = "" },
                        onSort = { sort(it) },
                        onOpen = onOpenApp,
                        onClear = { clear(listOf(thread)) },
                        onSaveLink = { saveLink(it) },
                    )
                    HorizontalDivider(color = Calm.Line)
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        color = Calm.Quiet,
        fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

private fun whenText(at: Long, now: Long): String {
    val zone = ZoneId.systemDefault()
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val pattern = when {
        then.toLocalDate() == today -> "HH:mm"
        then.toLocalDate().isAfter(today.minusDays(7)) -> "EEE"
        else -> "d MMM"
    }
    return then.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadRow(
    thread: Thread,
    sorting: Sorting,
    now: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSort: (Sorting) -> Unit,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
    onSaveLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val labels = remember(thread.items.map { it.packageName }) {
        thread.items.associate { it.packageName to appLabel(context, it.packageName) }
    }
    val key = InboxLogic.senderKey(thread.who)
    val group = sorting.groups[key] ?: Group.All
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(thread.who, color = Calm.Text, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(whenText(thread.at, now), color = Calm.Quiet, fontSize = 13.sp)
            }
            if (thread.reason.isNotEmpty()) Text(thread.reason, color = Calm.Text, fontSize = 14.sp)
            val parts = thread.items.map { InboxLogic.sourceLabel(it.kind, labels.getValue(it.packageName), it.count) } +
                listOfNotNull(
                    if (thread.links.isNotEmpty()) "link" else null,
                    if (group != Group.All) group.name else null,
                    sorting.snoozedUntil[key]?.takeIf { thread.section == Section.Later }?.let { "back " + whenText(it, now) },
                )
            Text(parts.joinToString(" \u00B7 "), color = Calm.Quiet, fontSize = 14.sp)
        }
        if (expanded) {
            var text by remember(thread.id) { mutableStateOf("") }
            var status by remember(thread.id) { mutableStateOf<String?>(null) }
            var choosingLater by remember(thread.id) { mutableStateOf(false) }
            val replyTo = thread.items.firstOrNull { it.kind != SourceKind.Call && ReplyStore.canReply(it.key) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                if (replyTo != null) {
                    val hint = "Reply on " + labels.getValue(replyTo.packageName)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (text.isEmpty()) Text(hint, color = Calm.Quiet, fontSize = 18.sp)
                            inner()
                        },
                    )
                    HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 6.dp))
                    Action("Send") {
                        val r = ReplyStore.reply(replyTo.key, text)
                        status = ReplyStore.message(r)
                        if (r == ReplyResult.Sent) { text = ""; MessageInbox.answered(replyTo.key) }
                    }
                } else if (thread.items.any { it.kind != SourceKind.Call }) {
                    Text("Reply is not available. Open the app.", color = Calm.Quiet, fontSize = 14.sp)
                }
                status?.let { Text(it, color = Calm.Quiet, fontSize = 13.sp) }
                thread.links.forEach { url ->
                    Action("Read later: " + ReadList.shortUrl(url)) { onSaveLink(url) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    thread.items.map { it.packageName }.distinct().forEach { pkg ->
                        Action("Open " + labels.getValue(pkg)) { onOpen(pkg) }
                    }
                    Action("Clear", onClear)
                    if (thread.section == Section.Later) Action("Bring back") { onSort(sorting.copy(snoozedUntil = sorting.snoozedUntil - key)) }
                    else Action("Later") { choosingLater = !choosingLater }
                }
                if (choosingLater) FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    InboxLogic.snoozes(now).forEach { snooze ->
                        Action(snooze.label) { onSort(sorting.copy(snoozedUntil = sorting.snoozedUntil + (key to snooze.until))) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    val important = key in sorting.important
                    val quiet = key in sorting.quiet
                    Action(if (important) "Not important" else "Important") {
                        onSort(sorting.copy(important = if (important) sorting.important - key else sorting.important + key, quiet = sorting.quiet - key))
                    }
                    Action(if (quiet) "Not quiet" else "Quiet") {
                        onSort(sorting.copy(quiet = if (quiet) sorting.quiet - key else sorting.quiet + key, important = sorting.important - key))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Text("Group", color = Calm.Quiet, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
                    listOf(Group.Work, Group.Personal, Group.All).forEach { g ->
                        Text(
                            if (g == Group.All) "None" else g.name,
                            color = if (g == group) Calm.Text else Calm.Quiet,
                            fontSize = 14.sp,
                            modifier = Modifier.clickable {
                                onSort(sorting.copy(groups = if (g == Group.All) sorting.groups - key else sorting.groups + (key to g)))
                            }.padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun appLabel(context: Context, packageName: String): String = try {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
} catch (e: PackageManager.NameNotFoundException) {
    packageName
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Text(label, color = Calm.Text, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp))
}

/**
 * Calls [onRight] or [onLeft] after a horizontal swipe on [content]. Only horizontal drags are
 * claimed (after touch slop), so vertical scrolling inside [content] keeps working.
 */
@Composable
fun SwipeSideways(onRight: () -> Unit, onLeft: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val right by rememberUpdatedState(onRight)
    val left by rememberUpdatedState(onLeft)
    val thresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    Box(
        modifier.pointerInput(thresholdPx) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total > thresholdPx) right() else if (total < -thresholdPx) left(); total = 0f },
                onDragCancel = { total = 0f },
                onHorizontalDrag = { _, dx -> total += dx },
            )
        },
    ) { content() }
}
