package com.rohan.calmports

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import com.rohan.calmports.home.*
import com.rohan.calmports.inbox.CallReader
import com.rohan.calmports.inbox.Group
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.inbox.InboxLogic
import com.rohan.calmports.inbox.InboxPrefs
import com.rohan.calmports.inbox.Section
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.app.NotificationManagerCompat
import com.rohan.calmports.notify.MessageInbox
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.ports.Safety
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CalmTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    /** An app waiting behind the pause screen: the app, whether it opens calmly, the seconds to wait. */
    private var gate by mutableStateOf<Gate?>(null)

    private data class Gate(val app: PortedApp, val calm: Boolean, val seconds: Int, val note: String, val canOpen: Boolean)
    private var showModes by mutableStateOf(false)
    private var page by mutableStateOf(Page.Home)

    private enum class Page { Home, Inbox, ToRead }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CalmTheme {
                val g = gate
                if (showModes) {
                    com.rohan.calmports.modes.ModesScreen(onClose = { showModes = false; refresh++ })
                } else if (g != null) {
                    com.rohan.calmports.modes.FrictionGate(
                        appLabel = g.app.label,
                        seconds = g.seconds,
                        note = g.note,
                        canOpen = g.canOpen,
                        onOpen = {
                            com.rohan.calmports.modes.ModeEngine.recordOpen(this@MainActivity, g.app.packageName)
                            gate = null
                            launch(g.app, g.calm, CalmService.instance != null)
                        },
                        onCancel = { gate = null },
                    )
                } else if (page == Page.Inbox) {
                    com.rohan.calmports.inbox.InboxScreen(
                        onClose = { page = Page.Home; refresh++ },
                        onOpenApp = ::openFromInbox,
                        onToRead = { page = Page.ToRead },
                    )
                } else if (page == Page.ToRead) {
                    com.rohan.calmports.read.ToReadScreen(onClose = { page = Page.Home; refresh++ })
                } else {
                    com.rohan.calmports.inbox.SwipeSideways(
                        onRight = { page = Page.Inbox },
                        onLeft = { page = Page.ToRead },
                    ) { Home(refresh) { refresh++ } }
                }
            }
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { com.rohan.calmports.modes.ModeEngine.applyGrayscale(this@MainActivity); refresh++ } }
    }

    @Composable
    private fun Home(tick: Int, changed: () -> Unit) {
        val connected by CalmService.connected.collectAsState()
        var picking by remember { mutableStateOf(false) }
        val vault = remember { Vault(applicationContext) }
        var data by remember { mutableStateOf<HomeData?>(null) }
        LaunchedEffect(tick) {
            data = withContext(Dispatchers.IO) { runCatching { HomeData.load(applicationContext, vault) }.getOrNull() }
        }
        Column(
            Modifier
                .fillMaxSize()
                .background(Calm.Black)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text("Calm ports", color = Calm.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Your apps, shown as plain text. Nothing here leaves your phone.",
                color = Calm.Quiet,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            )
            if (!connected) {
                Text(
                    "Switch on \u201CCalm ports\u201D in Accessibility to open apps calmly.",
                    color = Calm.Text,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        .padding(vertical = 8.dp),
                )
                Text(
                    "If it is greyed out: open App info for this app, tap the \u22EE menu, choose \u201CAllow restricted settings\u201D, then try again. Tap here for App info.",
                    color = Calm.Quiet,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")),
                            )
                        }
                        .padding(bottom = 12.dp),
                )
            }
            if (picking) Picker(tick, changed) { picking = false } else Apps(tick, connected, data, vault, changed) { picking = true }
        }
    }

    @Composable
    private fun Apps(tick: Int, connected: Boolean, data: HomeData?, vault: Vault, changed: () -> Unit, onChoose: () -> Unit) {
        var query by remember { mutableStateOf("") }
        var notice by remember { mutableStateOf("") }
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(15_000) } }
        val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) { vault.remember(uri); changed() }
        }
        val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changed() }
        val action = remember(query, tick) { ActionParser.parse(query, TodoFormat.today()) }
        val runAction: (QuickAction) -> Unit = { a ->
            if (a is QuickAction.Assistant) {
                notice = if (AssistantHandoff.send(this, a.command)) "" else "No Google app found to ask."
                query = ""
            } else lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        when (a) {
                            is QuickAction.Todo -> vault.addTodoLine(a.line())
                            is QuickAction.Note -> vault.addNote(a.text)
                            is QuickAction.Read -> vault.addToRead(a.text)
                            is QuickAction.Assistant -> false
                        }
                    }.getOrDefault(false)
                }
                notice = if (ok) "Saved to Kula" else "Could not save. Choose your Kula folder first."
                if (ok) query = ""
                changed()
            }
        }
        // The current mode hides some apps from the list; searching still finds them.
        val allApps = remember(tick) { PortedApps.launchable(this) }
        val calmApps = remember(tick) { PortedApps.chosen(this) }
        val hideForMode = query.isBlank()
        val all = if (hideForMode) allApps.filter { com.rohan.calmports.modes.ModeEngine.isAppVisible(this, it.packageName) } else allApps
        val calm = if (hideForMode) calmApps.filter { com.rohan.calmports.modes.ModeEngine.isAppVisible(this, it.packageName) } else calmApps
        val calmPackages = calm.map { it.packageName }.toSet()
        val q = query.trim()
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = Calm.Text, fontSize = 44.sp, fontWeight = FontWeight.Light,
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())),
            color = Calm.Quiet, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        data?.dots?.let { dots -> DotBar(dots, now.hour) }
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
            cursorBrush = SolidColor(Calm.Text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                if (action != null) { runAction(action); return@KeyboardActions }
                val first = (calm + all).firstOrNull { it.label.contains(q, ignoreCase = true) }
                if (q.isNotEmpty() && first != null) open(first, first.packageName in calmPackages, connected)
            }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (query.isEmpty()) Text("Search, or: todo call mum friday at 9am", color = Calm.Quiet, fontSize = 18.sp)
                inner()
            },
        )
        HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 8.dp))
        if (notice.isNotEmpty()) Text(notice, color = Calm.Quiet, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        LazyColumn {
            if (action != null) item {
                Text(
                    when (action) {
                        is QuickAction.Todo -> action.describe(TodoFormat.today())
                        is QuickAction.Note -> action.describe()
                        is QuickAction.Read -> action.describe()
                        is QuickAction.Assistant -> action.describe()
                    },
                    color = Calm.Text, fontSize = 19.sp,
                    modifier = Modifier.fillMaxWidth().clickable { runAction(action) }.padding(vertical = 12.dp),
                )
            }
            if (q.isEmpty()) {
                item {
                    Text(
                        "Speak to Kula",
                        color = Calm.Text, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { startActivity(Intent(this@MainActivity, CaptureActivity::class.java).putExtra(CaptureActivity.EXTRA_VOICE, true)) }
                            .padding(vertical = 10.dp),
                    )
                    Text(
                        "Capture to Kula",
                        color = Calm.Text, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { startActivity(Intent(this@MainActivity, CaptureActivity::class.java)) }
                            .padding(vertical = 10.dp),
                    )
                }
                item { Today(data, { folder.launch(null) }, { calendarPermission.launch(it) }) }
                item { Waiting(tick) }
                if (calm.isNotEmpty()) item { SectionLabel("Calm") }
                items(calm, key = { "c" + it.packageName }) { app -> AppRow(app, true, connected) }
                item {
                    Text(
                        "Choose calm apps",
                        color = Calm.Quiet,
                        fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onChoose).padding(vertical = 12.dp),
                    )
                    SectionLabel("All apps")
                }
                items(all, key = { "a" + it.packageName }) { app -> AppRow(app, false, connected) }
                item {
                    SwipeRow(tick, connected, changed); HomeRow(tick, changed)
                    Text(
                        "Modes, pauses and Seal",
                        color = Calm.Text, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { showModes = true }.padding(bottom = 24.dp),
                    )
                }
            } else {
                val hits = (calm + all.filter { it.packageName !in calmPackages }).filter { it.label.contains(q, ignoreCase = true) }
                items(hits, key = { "s" + it.packageName }) { app -> AppRow(app, app.packageName in calmPackages, connected) }
            }
        }
    }

    /** The two places things wait: the inbox (with whoever needs you) and To read. */
    @Composable
    private fun Waiting(tick: Int) {
        val conversations by MessageInbox.list.collectAsState()
        val vault = remember { Vault(applicationContext) }
        var calls by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
        var unread by remember { mutableIntStateOf(0) }
        LaunchedEffect(tick) {
            withContext(Dispatchers.IO) {
                calls = runCatching { CallReader.missed(applicationContext) }.getOrDefault(emptyList())
                unread = runCatching { vault.readList().count { !it.done } }.getOrDefault(0)
            }
        }
        val prefs = remember(tick) { InboxPrefs(applicationContext) }
        val threads = InboxLogic.organize(
            InboxLogic.merge(conversations, InboxLogic.undismissed(calls, prefs.dismissedCalls())),
            prefs.load(), Group.All, System.currentTimeMillis(),
        ).filter { it.section != Section.Later && it.section != Section.Updates }
        val needs = threads.filter { it.section == Section.NeedsYou }

        Entry(
            "Inbox",
            when {
                needs.isNotEmpty() -> "${needs.size} need you, ${threads.size} waiting"
                threads.isNotEmpty() -> "${threads.size} waiting"
                else -> "Nothing waiting"
            },
        ) { page = Page.Inbox }
        needs.take(3).forEach { t ->
            Text(
                t.who + "  \u00B7 " + t.reason,
                color = Calm.Quiet, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().clickable { page = Page.Inbox }.padding(vertical = 4.dp),
            )
        }
        Entry("To read", if (unread > 0) "$unread unread" else "Nothing saved") { page = Page.ToRead }
        if (!NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)) {
            Setup("Show who messaged: allow Notification access") {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
    }

    @Composable
    private fun Entry(name: String, state: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(name, color = Calm.Text, fontSize = 19.sp)
            Text(state, color = Calm.Quiet, fontSize = 15.sp)
        }
    }

    /** Opened from the inbox: modes and pauses still apply, and chat apps open calmly. */
    private fun openFromInbox(pkg: String) {
        val app = PortedApps.launchable(this).firstOrNull { it.packageName == pkg }
        if (app != null) open(app, pkg in MessageInbox.sources, CalmService.instance != null)
        else packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
    }

    @Composable
    private fun SectionLabel(text: String) =
        Text(text.uppercase(), color = Calm.Quiet, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))

    @Composable
    private fun AppRow(app: PortedApp, calm: Boolean, connected: Boolean) {
        val blocked = Safety.blocked(app.packageName)
        Text(
            app.label,
            color = if (blocked) Calm.Quiet else Calm.Text,
            fontSize = 19.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open(app, calm, connected) }
                .padding(vertical = 11.dp),
        )
    }

    /** Calm apps open calmly (once Accessibility is on); everything else opens normally. */
    private fun open(app: PortedApp, calm: Boolean, connected: Boolean) {
        when (val d = com.rohan.calmports.modes.ModeEngine.decide(this, app.packageName)) {
            is com.rohan.calmports.modes.OpenDecision.Open -> launch(app, calm, connected)
            is com.rohan.calmports.modes.OpenDecision.Wait -> gate = Gate(app, calm, d.seconds, d.note, true)
            is com.rohan.calmports.modes.OpenDecision.Blocked -> gate = Gate(app, calm, 0, d.note, false)
        }
    }

    private fun launch(app: PortedApp, calm: Boolean, connected: Boolean) {
        if (calm && connected && !Safety.blocked(app.packageName)) {
            CalmService.instance?.startSession(app)
        } else {
            packageManager.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) }
        }
    }

    @Composable
    private fun SwipeRow(tick: Int, connected: Boolean, changed: () -> Unit) {
        val on = remember(tick) { CalmService.swipeEnabled(this) }
        Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp)) {
            HorizontalDivider(color = Calm.Line)
            Text(
                "Swipe up on the home screen opens this: " + if (on) "On" else "Off",
                color = if (connected) Calm.Text else Calm.Quiet,
                fontSize = 16.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = connected) { CalmService.setSwipe(this@MainActivity, !on); changed() }
                    .padding(top = 14.dp),
            )
            Text(
                "Pixel launcher only. Off puts the Pixel drawer back.",
                color = Calm.Quiet,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    /** One list for the day: calendar events from every calendar, plus Kula to-dos that have a day. */
    @Composable
    private fun Today(data: HomeData?, pickFolder: () -> Unit, askCalendar: (String) -> Unit) {
        if (data == null) return
        data.agenda.forEach { g ->
            SectionLabel(g.label)
            g.items.forEach { i ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(
                        if (i.kind == Kind.Todo) "\u25CB" else "\u2022",
                        color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        (if (i.time.isNotEmpty()) i.time + "  " else "") + i.title,
                        color = if (g.label == "Overdue") Calm.Quiet else Calm.Text, fontSize = 17.sp,
                    )
                }
            }
        }
        if (!data.vaultConnected) Setup("Connect your Kula folder (to-dos and notes)") { pickFolder() }
        if (!data.calendarGranted) Setup("Show my calendars") { askCalendar(android.Manifest.permission.READ_CALENDAR) }
        if (!data.usageGranted) Setup("Show the day dots (Usage access)") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }

    @Composable
    private fun Setup(text: String, go: () -> Unit) =
        Text(text, color = Calm.Quiet, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable(onClick = go).padding(vertical = 10.dp))

    /** 24 dots, one per hour: white used, red distracting, dim quiet. The current hour is ringed. */
    @Composable
    private fun DotBar(dots: List<Dot>, hour: Int) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            dots.forEachIndexed { h, d ->
                val color = when (d) { Dot.Distracted -> Color(0xFFD64545); Dot.Used -> Color.White; Dot.Quiet -> Color(0xFF2A2A2A) }
                Box(
                    Modifier.size(9.dp).clip(CircleShape).background(if (h > hour) Color.Transparent else color)
                        .border(1.dp, if (h == hour) Color.White else if (h > hour) Color(0xFF2A2A2A) else color, CircleShape),
                )
            }
        }
    }

    /** Switch between the Pixel launcher and this one as the home screen. */
    @Composable
    private fun HomeRow(tick: Int, changed: () -> Unit) {
        val on = remember(tick) { HomeMode.isOn(this) }
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "Use Calm ports as my home screen: " + if (on) "On" else "Off",
                color = Calm.Text, fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth().clickable {
                    HomeMode.set(this@MainActivity, !on)
                    if (!on) startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                    changed()
                }.padding(top = 4.dp),
            )
            Text(
                if (on) "Pick Calm ports under Home app. Off puts the Pixel launcher straight back."
                else "On lets you choose Calm ports as the home app. Pixel stays installed either way.",
                color = Calm.Quiet, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    @Composable
    private fun Picker(tick: Int, changed: () -> Unit, onDone: () -> Unit) {
        var query by remember { mutableStateOf("") }
        val all = remember(tick) { PortedApps.launchable(this) }
        val picked = remember(tick) { PortedApps.chosenPackages(this) }
        val shown = all.filter { it.label.contains(query.trim(), ignoreCase = true) }
        Text("Done", color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onDone).padding(bottom = 10.dp))
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
            cursorBrush = SolidColor(Calm.Text),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (query.isEmpty()) Text("Search apps", color = Calm.Quiet, fontSize = 18.sp)
                inner()
            },
        )
        HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn {
            items(shown, key = { it.packageName }) { app: PortedApp ->
                val on = app.packageName in picked && !Safety.blocked(app.packageName)
                val blocked = Safety.blocked(app.packageName)
                Text(
                    (if (on) "[x] " else "[ ] ") + app.label + if (blocked) "  (never calm: money, passwords or settings)" else "",
                    color = if (on) Calm.Text else Calm.Quiet,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !blocked) { PortedApps.choose(this@MainActivity, app.packageName, !on); changed() }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}
