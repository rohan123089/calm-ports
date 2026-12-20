package com.rohan.calmports

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CalmTheme { Home(refresh) { refresh++ } } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh++ } }
    }

    @Composable
    private fun Home(tick: Int, changed: () -> Unit) {
        val connected by CalmService.connected.collectAsState()
        var picking by remember { mutableStateOf(false) }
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
            if (picking) Picker(tick, changed) { picking = false } else Apps(tick, connected, changed) { picking = true }
        }
    }

    @Composable
    private fun Apps(tick: Int, connected: Boolean, changed: () -> Unit, onChoose: () -> Unit) {
        var query by remember { mutableStateOf("") }
        val all = remember(tick) { PortedApps.launchable(this) }
        val calm = remember(tick) { PortedApps.chosen(this) }
        val calmPackages = calm.map { it.packageName }.toSet()
        val q = query.trim()
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
            cursorBrush = SolidColor(Calm.Text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                val first = (calm + all).firstOrNull { it.label.contains(q, ignoreCase = true) }
                if (q.isNotEmpty() && first != null) open(first, first.packageName in calmPackages, connected)
            }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (query.isEmpty()) Text("Search apps", color = Calm.Quiet, fontSize = 18.sp)
                inner()
            },
        )
        HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn {
            if (q.isEmpty()) {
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
                item { SwipeRow(tick, connected, changed) }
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
