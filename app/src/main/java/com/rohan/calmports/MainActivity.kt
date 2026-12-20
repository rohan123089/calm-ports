package com.rohan.calmports

import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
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
        setContent { CalmTheme { Home(refresh) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh++ } }
    }

    private fun installed(app: PortedApp): Boolean = try {
        packageManager.getPackageInfo(app.packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    @Composable
    private fun Home(@Suppress("UNUSED_PARAMETER") tick: Int) {
        val connected by CalmService.connected.collectAsState()
        Column(
            Modifier
                .fillMaxSize()
                .background(Calm.Black)
                .statusBarsPadding()
                .padding(20.dp),
        ) {
            Text("Calm ports", color = Calm.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Chosen apps, shown as plain text. Nothing here leaves your phone.",
                color = Calm.Quiet,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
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
            PortedApps.all.forEach { app ->
                val ok = installed(app)
                Text(
                    app.label + if (ok) "" else "  (not installed)",
                    color = if (ok && connected) Calm.Text else Calm.Quiet,
                    fontSize = 20.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = ok && connected) { CalmService.instance?.startSession(app) }
                        .padding(vertical = 14.dp),
                )
            }
        }
    }
}
