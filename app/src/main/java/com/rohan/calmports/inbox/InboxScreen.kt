package com.rohan.calmports.inbox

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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One place for messages, email and missed calls. Plain text on black; nothing leaves the phone. */
@Composable
fun InboxScreen(onClose: () -> Unit, onOpenApp: (packageName: String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs(context) }
    val vault = remember { Vault(context) }
    val scope = rememberCoroutineScope()
    val conversations by MessageInbox.list.collectAsState()
    val voicemail by MessageInbox.voicemail.collectAsState()
    var flagged by remember { mutableStateOf(prefs.flagged()) }
    var assignments by remember { mutableStateOf(prefs.groups()) }
    var group by remember { mutableStateOf(Group.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var calls by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    var dismissedCalls by remember { mutableStateOf(setOf<String>()) }
    var granted by remember { mutableStateOf(CallReader.hasPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    BackHandler(onBack = onClose)
    LaunchedEffect(granted) { calls = if (granted) CallReader.missed(context) else emptyList() }

    val all = InboxLogic.merge(conversations, calls.filter { it.key !in dismissedCalls })
    val shown = InboxLogic.view(all, flagged, group, assignments)

    fun toggleFlag(key: String) {
        flagged = if (key in flagged) flagged - key else flagged + key
        prefs.saveFlagged(flagged)
    }

    fun setGroup(who: String, g: Group) {
        val k = InboxLogic.senderKey(who)
        assignments = if (g == Group.All) assignments - k else assignments + (k to g)
        prefs.saveGroups(assignments)
    }

    fun clear(item: InboxItem) {
        if (item.kind == SourceKind.Call) dismissedCalls = dismissedCalls + item.key
        else { MessageInbox.clear(item.key); ReplyStore.forget(item.key) }
        if (item.key in flagged) toggleFlag(item.key)
        expanded = null
    }

    Column(Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Back", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onClose))
            Text("Inbox", color = Calm.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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
        LazyColumn(Modifier.fillMaxSize()) {
            if (voicemail) item(key = "voicemail") {
                Text(
                    "You have a voicemail.",
                    color = Calm.Quiet,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (!granted) item(key = "calls-permission") {
                Text(
                    "Show missed calls",
                    color = Calm.Quiet,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().clickable { launcher.launch(CallReader.PERMISSION) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (shown.isEmpty()) item(key = "empty") {
                Text("Nothing waiting.", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.padding(20.dp))
            }
            items(shown, key = { it.key }) { item ->
                InboxRow(
                    item = item,
                    flagged = item.key in flagged,
                    group = assignments[InboxLogic.senderKey(item.who)] ?: Group.All,
                    expanded = expanded == item.key,
                    onToggle = { expanded = if (expanded == item.key) null else item.key },
                    onFlag = { toggleFlag(item.key) },
                    onGroup = { setGroup(item.who, it) },
                    onOpen = { onOpenApp(item.packageName) },
                    onClear = { clear(item) },
                    onSaveToKula = { appLabel, onResult ->
                        val noteText = "Follow up: ${item.who} (${InboxLogic.sourceLabel(item.kind, appLabel)})"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    vault.addCaptureResult(noteText, why = "", source = "calm-ports-inbox")
                                }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                            }
                            val msg = when (result) {
                                SaveResult.Saved -> "Saved to Kula"
                                SaveResult.NoVault -> "Choose your Kula folder on Home first."
                                SaveResult.PermissionLost -> "Kula folder permission was lost. Reconnect on Home."
                                SaveResult.Conflict -> "Conflict saving to Kula. Try again."
                                is SaveResult.IoError -> "Could not save to Kula."
                            }
                            onResult(msg)
                        }
                    },
                )
                HorizontalDivider(color = Calm.Line)
            }
        }
    }
}

@Composable
private fun InboxRow(
    item: InboxItem,
    flagged: Boolean,
    group: Group,
    expanded: Boolean,
    onToggle: () -> Unit,
    onFlag: () -> Unit,
    onGroup: (Group) -> Unit,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    onSaveToKula: (appLabel: String, onResult: (String) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val appLabel = remember(item.packageName) {
        try {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(item.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            item.packageName
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text((if (flagged) "* " else "") + item.who, color = Calm.Text, fontSize = 18.sp, maxLines = 1)
            val count = if (item.count > 1) ", ${item.count}" else ""
            val grp = if (group != Group.All) ", ${group.name}" else ""
            Text(InboxLogic.sourceLabel(item.kind, appLabel) + count + grp, color = Calm.Quiet, fontSize = 14.sp)
        }
        if (expanded) {
            var text by remember(item.key) { mutableStateOf("") }
            var status by remember(item.key) { mutableStateOf<String?>(null) }
            var kulaStatus by remember(item.key) { mutableStateOf<String?>(null) }
            var saving by remember(item.key) { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                if (item.kind != SourceKind.Call && ReplyStore.canReply(item.key)) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (text.isEmpty()) Text("Reply", color = Calm.Quiet, fontSize = 18.sp)
                            inner()
                        },
                    )
                    HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        "Send",
                        color = Calm.Text,
                        fontSize = 16.sp,
                        modifier = Modifier.clickable {
                            val r = ReplyStore.reply(item.key, text)
                            status = ReplyStore.message(r)
                            if (r == ReplyResult.Sent) text = ""
                        }.padding(vertical = 8.dp),
                    )
                } else if (item.kind != SourceKind.Call) {
                    Text("Reply is not available. Open the app.", color = Calm.Quiet, fontSize = 14.sp)
                }
                status?.let { Text(it, color = Calm.Quiet, fontSize = 13.sp) }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Action(if (flagged) "Unflag" else "Flag", onFlag)
                    Action("Open app", onOpen)
                    Action("Clear", onClear)
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Action(if (saving) "Saving..." else "Save to Kula") {
                        if (!saving) {
                            saving = true
                            kulaStatus = null
                            onSaveToKula(appLabel) { msg ->
                                saving = false
                                kulaStatus = msg
                            }
                        }
                    }
                }
                kulaStatus?.let {
                    Text(it, color = Calm.Quiet, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text("Group", color = Calm.Quiet, fontSize = 14.sp)
                    listOf(Group.Work, Group.Personal, Group.All).forEach { g ->
                        Text(
                            if (g == Group.All) "None" else g.name,
                            color = if (g == group) Calm.Text else Calm.Quiet,
                            fontSize = 14.sp,
                            modifier = Modifier.clickable { onGroup(g) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Text(label, color = Calm.Text, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onClick))
}

/**
 * Calls [onTrigger] after a rightward horizontal swipe on [content]. Only horizontal drags are
 * claimed (after touch slop), so vertical scrolling inside [content] keeps working.
 */
@Composable
fun SwipeRightToInbox(onTrigger: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val current by rememberUpdatedState(onTrigger)
    val thresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    Box(
        modifier.pointerInput(thresholdPx) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total > thresholdPx) current(); total = 0f },
                onDragCancel = { total = 0f },
                onHorizontalDrag = { _, dx -> total += dx },
            )
        },
    ) { content() }
}
