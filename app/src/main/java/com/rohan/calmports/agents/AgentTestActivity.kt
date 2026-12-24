package com.rohan.calmports.agents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.app.NotificationManagerCompat
import com.rohan.calmports.notify.MessageListener
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CalmTheme
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AgentTestUi(
    val apps: Map<Agent, PortedApp> = emptyMap(),
    val screenAccess: Boolean = false,
    val notificationAccess: Boolean = false,
    val running: Agent? = null,
    val results: Map<Agent, RunResult> = emptyMap(),
    val notes: List<AgentNote> = emptyList(),
    val replies: Map<Agent, String> = emptyMap(),
    val routine: String = "",
    val routineBusy: Boolean = false,
    val copied: Boolean = false,
)

interface AgentTestActions {
    fun close() = Unit
    fun screenAccess() = Unit
    fun notificationAccess() = Unit
    fun appInfo() = Unit
    fun run(agent: Agent, app: PortedApp, sending: Boolean) = Unit
    fun reply(note: AgentNote) = Unit
    fun fire(url: String, token: String) = Unit
    fun copy() = Unit
}

/** Finds out what calm ports can really do with each AI app on this phone, before Memo is built on it. */
class AgentTestActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { CalmTheme { Live() } }
    }

    override fun onResume() {
        super.onResume()
        refresh++
        MessageListener.syncOrRebind(this)
    }

    @Composable
    private fun Live() {
        val scope = rememberCoroutineScope()
        val connected by CalmService.connected.collectAsState()
        val running by AgentRunner.running.collectAsState()
        val results by AgentRunner.results.collectAsState()
        val notes by AgentWatch.notes.collectAsState()
        val apps = remember(refresh) { Agents.onPhone(this) }
        val listening = remember(refresh) { packageName in NotificationManagerCompat.getEnabledListenerPackages(this) }
        var replies by remember { mutableStateOf(emptyMap<Agent, String>()) }
        var routine by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var copied by remember { mutableStateOf(false) }
        val ui = AgentTestUi(apps, connected, listening, running, results, notes, replies, routine, busy, copied)
        AgentTestContent(
            ui,
            object : AgentTestActions {
                override fun close() = finish()
                override fun screenAccess() = go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                override fun notificationAccess() = go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                override fun appInfo() = go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                override fun run(agent: Agent, app: PortedApp, sending: Boolean) {
                    copied = false
                    AgentRunner.run(agent, app, sending)
                }
                override fun reply(note: AgentNote) {
                    val sent = AgentWatch.reply(note.key, AgentRunner.TEST_MESSAGE)
                    replies = replies + (note.agent to if (sent) "Handed over. Check that it arrived" else "Didn't go")
                }
                override fun fire(url: String, token: String) {
                    if (busy) return
                    busy = true
                    scope.launch {
                        routine = withContext(Dispatchers.IO) { RoutineFire.send(url, token, AgentRunner.TEST_MESSAGE) }
                        busy = false
                    }
                }
                override fun copy() {
                    val versions = apps.mapValues { (_, app) ->
                        runCatching { packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty() }.getOrDefault("")
                    }
                    val phone = "${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
                    val text = AgentReport.write(phone, apps, versions, results, notes, routine, replies)
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Calm ports agent test", text))
                    copied = true
                }
            },
        )
    }

    private fun go(intent: Intent) { runCatching { startActivity(intent) } }
}

@Composable
fun AgentTestContent(ui: AgentTestUi, act: AgentTestActions) {
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    Screen {
        Header("Agent test", onBack = act::close) {
            Action(if (ui.copied) "Copied" else "Copy report", act::copy, color = Calm.Quiet)
        }
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (!ui.screenAccess || !ui.notificationAccess) {
                item {
                    SectionLabel("Turn on first")
                    if (!ui.screenAccess) ListRow("Screen access", detail = "To find the message box and tap Send", onClick = act::screenAccess)
                    if (!ui.notificationAccess) ListRow("Notification access", detail = "To see when an agent finishes", onClick = act::notificationAccess)
                    ListRow("App info", detail = "If Android calls these restricted: three dots, then Allow restricted settings", onClick = act::appInfo)
                }
            }
            item {
                SectionLabel("Sending through the app")
                Note("Check only looks. Send test types one line and sends it to the real agent. Don't touch the phone until it comes back.")
            }
            items(Agent.entries.toList(), key = { it.name }) { agent ->
                val app = ui.apps[agent]
                val state = when {
                    app == null -> "Not found on this phone"
                    ui.running == agent -> "Testing"
                    else -> ui.results[agent]?.let(AgentReport::line) ?: "Not tested yet"
                }
                ListRow(agent.label, detail = state)
                if (app != null) {
                    val free = ui.running == null && ui.screenAccess
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Action("Check", { act.run(agent, app, false) }, enabled = free)
                        Action("Send test", { act.run(agent, app, true) }, enabled = free)
                    }
                }
            }
            item {
                SectionLabel("Notifications seen")
                if (ui.notes.isEmpty()) Note("None yet. Send a test, then leave this app until the agent finishes.")
            }
            items(ui.notes, key = { it.key }) { note ->
                val state = when {
                    !note.showing -> "Gone"
                    note.running -> "Still running"
                    else -> "Finished or needs you"
                }
                ListRow(note.agent.label, detail = state + if (note.canReply) ", can be answered from here" else "")
                if (note.canReply) {
                    Row(Modifier.padding(horizontal = Space.Side)) { Action("Send test reply", { act.reply(note) }) }
                }
            }
            items(ui.replies.toList(), key = { "reply:${it.first.name}" }) { (agent, words) -> Note("${agent.label} reply: $words") }
            item {
                SectionLabel("Claude Code, no app opened")
                Note("Optional. Needs a routine with an API trigger, made at claude.ai/code/routines. The key is forgotten when you leave this screen.")
                Row(Modifier.padding(horizontal = Space.Side)) { Input(url, { url = it }, "Routine address", underline = true) }
                Row(Modifier.padding(horizontal = Space.Side)) {
                    Input(
                        token, { token = it }, "Routine key", underline = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
                Row(Modifier.padding(horizontal = Space.Side)) {
                    Action(
                        if (ui.routineBusy) "Sending" else "Start a test run", { act.fire(url, token) },
                        enabled = !ui.routineBusy && url.isNotBlank() && token.isNotBlank(),
                    )
                }
                if (ui.routine.isNotEmpty()) Note(ui.routine)
            }
        }
    }
}
