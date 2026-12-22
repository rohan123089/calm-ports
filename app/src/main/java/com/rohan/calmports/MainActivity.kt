package com.rohan.calmports

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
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
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultStatus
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.rohan.calmports.ui.KulaInboxScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    /** An app waiting behind the pause screen: the app, whether it opens calmly, the seconds to wait. */
    private var gate by mutableStateOf<Triple<PortedApp, Boolean, Int>?>(null)
    private var showModes by mutableStateOf(false)
    private var showKulaInbox by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            CalmTheme {
                var inbox by mutableStateOf(false)
                val g = gate
                if (showModes) {
                    com.rohan.calmports.modes.ModesScreen(onClose = { showModes = false; refresh++ })
                } else if (showKulaInbox) {
                    KulaInboxScreen(
                        vault = remember { Vault(applicationContext) },
                        onClose = { showKulaInbox = false; refresh++ },
                    )
                } else if (g != null) {
                    com.rohan.calmports.modes.FrictionGate(
                        appLabel = g.first.label,
                        seconds = g.third,
                        onOpen = {
                            com.rohan.calmports.modes.ModeEngine.recordOpen(this@MainActivity, g.first.packageName)
                            gate = null
                            launch(g.first, g.second, CalmService.instance != null)
                        },
                        onCancel = { gate = null },
                    )
                } else if (inbox) {
                    com.rohan.calmports.inbox.InboxScreen(
                        onClose = { inbox = false },
                        onOpenApp = { pkg -> launchExternalApp(pkg) },
                    )
                } else {
                    com.rohan.calmports.inbox.SwipeRightToInbox(onTrigger = { inbox = true }) { Home(refresh) { refresh++ } }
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
                .navigationBarsPadding()
                .imePadding()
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
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        when (a) {
                            is QuickAction.Todo -> vault.addTodoLineResult(a.line())
                            is QuickAction.Note -> vault.addCaptureResult(a.text)
                            is QuickAction.Assistant -> SaveResult.IoError("Unsupported action")
                        }
                    }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                }
                notice = when (result) {
                    SaveResult.Saved -> "Saved to Kula"
                    SaveResult.NoVault -> "Choose your Kula folder first."
                    SaveResult.PermissionLost -> "Kula folder permission was lost. Choose it again."
                    SaveResult.Conflict -> "Changed in Kula — try again."
                    is SaveResult.IoError ->
                        "Could not save to Kula." + if (result.message.isNotBlank()) " (${result.message})" else ""
                }
                if (result == SaveResult.Saved) query = ""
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
                    Text(
                        "Kula inbox",
                        color = Calm.Text, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { showKulaInbox = true }
                            .padding(vertical = 10.dp),
                    )
                }
                item {
                    Today(
                        data = data,
                        vault = vault,
                        pickFolder = { folder.launch(null) },
                        askCalendar = { calendarPermission.launch(it) },
                        onNotice = { notice = it },
                        changed = changed,
                    )
                }
                item { Messages(calm, connected) }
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
                    KulaFolderRow(data, vault, { folder.launch(null) }, changed)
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

    /** Who has messaged, from notifications: names and counts only. Tap to open that app calmly. */
    @Composable
    private fun Messages(calm: List<PortedApp>, connected: Boolean) {
        val inbox by MessageInbox.list.collectAsState()
        val allowed = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        if (!allowed) {
            Text(
                "Show who messaged: allow Notification access",
                color = Calm.Quiet,
                fontSize = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    .padding(vertical = 10.dp),
            )
            return
        }
        if (inbox.isEmpty()) return
        SectionLabel("Messages")
        inbox.forEach { c ->
            Text(
                c.who + if (c.count > 1) "  \u00B7 ${c.count}" else "",
                color = Calm.Text,
                fontSize = 19.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        MessageInbox.clear(c.key)
                        (calm.firstOrNull { it.packageName == c.packageName }
                            ?: PortedApps.launchable(this@MainActivity).firstOrNull { it.packageName == c.packageName })
                            ?.let { open(it, true, connected) }
                    }
                    .padding(vertical = 10.dp),
            )
        }
        Text(
            "Clear",
            color = Calm.Quiet,
            fontSize = 14.sp,
            modifier = Modifier.clickable { MessageInbox.clearAll() }.padding(vertical = 8.dp),
        )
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
        val wait = com.rohan.calmports.modes.ModeEngine.delayFor(this, app.packageName)
        if (wait > 0) gate = Triple(app, calm, wait) else launch(app, calm, connected)
    }

    private fun launch(app: PortedApp, calm: Boolean, connected: Boolean) {
        if (calm && connected && !Safety.blocked(app.packageName)) {
            CalmService.instance?.startSession(app)
        } else {
            launchExternalApp(app.packageName)
        }
    }

    /** Launch apps in their own task so Recents and quick-switching keep every open app separate. */
    private fun launchExternalApp(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }?.let { startActivity(it) }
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
                "Pixel launcher only. Keeps Pixel Recents and Screenshot working; Off puts the Pixel drawer back.",
                color = Calm.Quiet,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    /** One list for the day: calendar events from every calendar, plus Kula to-dos that have a day. */
    @Composable
    private fun Today(
        data: HomeData?,
        vault: Vault,
        pickFolder: () -> Unit,
        askCalendar: (String) -> Unit,
        onNotice: (String) -> Unit,
        changed: () -> Unit,
    ) {
        if (data == null) return
        var expandedKey by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }

        fun applyTodoEdit(item: AgendaItem, op: (com.rohan.calmports.kula.SafeEdit.Snapshot) -> SaveResult) {
            if (busy) return
            val snapshot = data.todoSnapshots[item.sourceRel]
            if (snapshot == null) {
                expandedKey = null
                onNotice("Changed in Kula — refreshed. Try again.")
                changed()
                return
            }
            busy = true
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { op(snapshot) }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                }
                busy = false
                when (result) {
                    SaveResult.Saved -> {
                        expandedKey = null
                        onNotice("Updated in Kula")
                        changed()
                    }
                    SaveResult.Conflict -> {
                        expandedKey = null
                        onNotice("Changed in Kula — refreshed. Try again.")
                        changed()
                    }
                    SaveResult.PermissionLost -> {
                        expandedKey = null
                        onNotice("Kula folder permission was lost. Reconnect below.")
                        changed()
                    }
                    SaveResult.NoVault -> {
                        expandedKey = null
                        onNotice("Choose your Kula folder first.")
                        changed()
                    }
                    is SaveResult.IoError -> {
                        onNotice(
                            "Could not update in Kula." +
                                if (result.message.isNotBlank()) " (${result.message})" else "",
                        )
                    }
                }
            }
        }

        data.agenda.forEach { g ->
            SectionLabel(g.label)
            g.items.forEachIndexed { idx, i ->
                val editable = i.kind == Kind.Todo && i.sourceRel.isNotEmpty() && i.rawTaskText.isNotEmpty()
                val key = "${g.label}|$idx|${i.sourceRel}|${i.rawTaskText}"
                val expanded = editable && expandedKey == key
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = editable) {
                                expandedKey = if (expanded) null else key
                            }
                            .padding(vertical = 5.dp),
                    ) {
                        Text(
                            if (i.kind == Kind.Todo) "\u25CB" else "\u2022",
                            color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.padding(end = 8.dp),
                        )
                        Text(
                            (if (i.time.isNotEmpty()) i.time + "  " else "") + i.title,
                            color = if (g.label == "Overdue") Calm.Quiet else Calm.Text, fontSize = 17.sp,
                        )
                    }
                    if (expanded) {
                        val today = TodoFormat.today()
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, top = 2.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                TodoAction("Done", enabled = !busy) {
                                    applyTodoEdit(i) { snap -> vault.tickTodo(i.sourceRel, snap, i.rawTaskText) }
                                }
                                TodoAction("Today", enabled = !busy) {
                                    applyTodoEdit(i) { snap -> vault.rescheduleTodo(i.sourceRel, snap, i.rawTaskText, today) }
                                }
                                TodoAction("Tomorrow", enabled = !busy) {
                                    applyTodoEdit(i) { snap ->
                                        vault.rescheduleTodo(i.sourceRel, snap, i.rawTaskText, TodoFormat.addDays(today, 1))
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                TodoAction("+1 week", enabled = !busy) {
                                    applyTodoEdit(i) { snap ->
                                        vault.rescheduleTodo(i.sourceRel, snap, i.rawTaskText, TodoFormat.addDays(today, 7))
                                    }
                                }
                                TodoAction("Clear due", color = Calm.Quiet, enabled = !busy) {
                                    applyTodoEdit(i) { snap -> vault.rescheduleTodo(i.sourceRel, snap, i.rawTaskText, "") }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!data.vaultConnected) {
            val prompt = if (data.vaultStatus == VaultStatus.PermissionLost) {
                "Reconnect your Kula folder (permission was lost)"
            } else {
                "Connect your Kula folder (to-dos and notes)"
            }
            Setup(prompt) { pickFolder() }
        }
        if (!data.calendarGranted) Setup("Show my calendars") { askCalendar(android.Manifest.permission.READ_CALENDAR) }
        if (!data.usageGranted) Setup("Show the day dots (Usage access)") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }

    @Composable
    private fun TodoAction(
        label: String,
        color: Color = Calm.Text,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) = Text(
        label,
        color = if (enabled) color else Calm.Quiet,
        fontSize = 14.sp,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
    )

    @Composable
    private fun KulaFolderRow(data: HomeData?, vault: Vault, pickFolder: () -> Unit, changed: () -> Unit) {
        val status = data?.vaultStatus ?: vault.vaultStatus()
        val label = when (status) {
            VaultStatus.Connected -> "Kula folder: Connected"
            VaultStatus.PermissionLost -> "Kula folder: Permission lost"
            VaultStatus.Missing -> "Kula folder: Not connected"
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(label, color = Calm.Text, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    if (status == VaultStatus.Connected) "Change folder" else "Choose folder",
                    color = Calm.Quiet,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable(onClick = pickFolder).padding(vertical = 4.dp),
                )
                if (vault.treeUri != null) {
                    Text(
                        "Disconnect",
                        color = Calm.Quiet,
                        fontSize = 14.sp,
                        modifier = Modifier.clickable {
                            vault.disconnect()
                            changed()
                        }.padding(vertical = 4.dp),
                    )
                }
            }
        }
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
                if (on) "Pick Calm ports under Home app. On some Pixels, Recents Screenshot/Select buttons only work with Pixel launcher; Power + Vol Down and the Calm menu's Screenshot still work. Off puts Pixel straight back."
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
