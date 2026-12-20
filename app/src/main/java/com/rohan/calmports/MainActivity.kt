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
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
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
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
            )
            if (!connected) {
                Text(
                    "Switch on \u201CCalm ports\u201D in Accessibility to begin.",
                    color = Calm.Text,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        .padding(vertical = 14.dp),
                )
            }
            if (picking) Picker(tick, changed) { picking = false } else Chosen(tick, connected) { picking = true }
        }
    }

    @Composable
    private fun Chosen(tick: Int, connected: Boolean, onAdd: () -> Unit) {
        val apps = remember(tick) { PortedApps.chosen(this) }
        LazyColumn {
            items(apps, key = { it.packageName }) { app ->
                Text(
                    app.label,
                    color = if (connected) Calm.Text else Calm.Quiet,
                    fontSize = 20.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = connected) { CalmService.instance?.startSession(app) }
                        .padding(vertical = 14.dp),
                )
            }
            item {
                HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(top = 8.dp))
                Text(
                    "Add or remove apps",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onAdd).padding(vertical = 16.dp),
                )
            }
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
                val on = app.packageName in picked
                Text(
                    (if (on) "[x] " else "[ ] ") + app.label,
                    color = if (on) Calm.Text else Calm.Quiet,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { PortedApps.choose(this@MainActivity, app.packageName, !on); changed() }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}
