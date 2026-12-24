package com.rohan.calmports.setup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rohan.calmports.HomeMode
import com.rohan.calmports.calendar.CalendarReader
import com.rohan.calmports.home.ContactsReader
import com.rohan.calmports.home.UsageReader
import com.rohan.calmports.inbox.CallReader
import com.rohan.calmports.modes.GrayscaleController
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.Vault

enum class Step(val title: String, val what: String) {
    Home("Use as home screen", "This screen when you press Home"),
    Notifications("Notification access", "Messages and mail in the inbox"),
    Accessibility("Accessibility", "Opening apps as calm text"),
    Calendar("Calendar", "Your events, read only"),
    Calls("Call log", "Missed calls in the inbox"),
    Contacts("Contacts (optional)", "Find people in Search"),
    Weather("Weather (optional)", "Approximate location for Home"),
    Usage("Usage access", "The day dots and daily limits"),
    Kula("Kula folder", "To-dos, notes and capture"),
    Grayscale("Grayscale (optional)", "Needs one command from a computer"),
}

/** Which steps are done right now. */
fun doneSteps(ctx: Context): Set<Step> = buildSet {
    if (HomeMode.isDefault(ctx)) add(Step.Home)
    if (ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)) add(Step.Notifications)
    if (CalmService.isEnabled(ctx)) add(Step.Accessibility)
    if (CalendarReader.granted(ctx)) add(Step.Calendar)
    if (CallReader.hasPermission(ctx)) add(Step.Calls)
    if (ContactsReader.hasPermission(ctx)) add(Step.Contacts)
    if (com.rohan.calmports.home.WeatherReader.hasPermission(ctx)) add(Step.Weather)
    if (UsageReader.granted(ctx)) add(Step.Usage)
    if (Vault(ctx.applicationContext).hasVault()) add(Step.Kula)
    if (GrayscaleController.canWrite(ctx)) add(Step.Grayscale)
}

/** Switched on, but not working right now, and why. */
fun stepTrouble(ctx: Context): Map<Step, String> = buildMap {
    val done = doneSteps(ctx)
    if (Step.Notifications in done && !com.rohan.calmports.notify.MessageListener.connected.value) put(Step.Notifications, "On, but Android hasn't connected it yet")
    if (Step.Accessibility in done && CalmService.instance == null) put(Step.Accessibility, "On, but not running. Turn it off and on again")
    if (Step.Weather in done) when (com.rohan.calmports.home.WeatherReader.problem) {
        com.rohan.calmports.home.WeatherProblem.LocationOff -> put(Step.Weather, "Allowed, but the phone's location is off")
        com.rohan.calmports.home.WeatherProblem.NoLocation -> put(Step.Weather, "Allowed, but no location found yet")
        com.rohan.calmports.home.WeatherProblem.NoAnswer -> put(Step.Weather, "Allowed, but the last try didn't load")
        null -> Unit
    }
}

/** The ones Home nags about, quietly, while missing. */
val ESSENTIAL = setOf(Step.Notifications, Step.Accessibility, Step.Calendar, Step.Kula)

@Composable
fun SetupScreen(tick: Int, changed: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val connected by CalmService.connected.collectAsState()
    val done = androidx.compose.runtime.remember(tick, connected) { doneSteps(context) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changed() }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { Vault(context.applicationContext).remember(uri); changed() }
    }
    fun go(intent: Intent) { runCatching { context.startActivity(intent) } }
    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    val hears by com.rohan.calmports.notify.MessageListener.connected.collectAsState()
    val trouble = androidx.compose.runtime.remember(tick, connected, hears) { stepTrouble(context) }
    SetupContent(done, onDone = onDone, onAppInfo = { go(appInfo) }, trouble = trouble) { step ->
        when (step) {
            Step.Home -> {
                val on = !HomeMode.isOn(context) || !HomeMode.isDefault(context)
                HomeMode.set(context, on)
                CalmService.instance?.refresh()
                if (on) go(Intent(Settings.ACTION_HOME_SETTINGS))
                changed()
            }
            Step.Notifications -> go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            Step.Accessibility -> go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Step.Calendar -> if (step in done) go(appInfo) else permission.launch(Manifest.permission.READ_CALENDAR)
            Step.Calls -> if (step in done) go(appInfo) else permission.launch(CallReader.PERMISSION)
            Step.Contacts -> if (step in done) go(appInfo) else permission.launch(ContactsReader.PERMISSION)
            Step.Weather -> if (step in done) go(appInfo) else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            Step.Usage -> go(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Step.Kula -> folder.launch(null)
            Step.Grayscale -> Unit
        }
    }
}

@Composable
fun SetupContent(done: Set<Step>, onDone: () -> Unit, onAppInfo: () -> Unit = {}, trouble: Map<Step, String> = emptyMap(), onStep: (Step) -> Unit) {
    Screen {
        Header("Setup") { Action("Done", onDone) }
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Note(
                    "Turn on what you want. Everything here can be changed later in Settings.",
                    Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
            items(Step.values().toList()) { step ->
                val on = step in done
                ListRow(step.title, detail = trouble[step] ?: step.what, trailing = if (step in trouble) "Check" else if (on) "On" else "Off", onClick = { onStep(step) })
                if (step == Step.Accessibility && !on) {
                    Text(
                        "Greyed out? Open App info, tap the three-dot menu, choose Allow restricted settings.",
                        style = Type.Detail,
                        color = Calm.Quiet,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onAppInfo)
                            .padding(start = Space.Side + 12.dp, end = Space.Side, bottom = 10.dp),
                    )
                }
                if (step == Step.Grayscale && !on) {
                    Text(
                        GrayscaleController.ADB_COMMAND,
                        style = Type.Label.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
                        color = Calm.Quiet,
                        modifier = Modifier.padding(start = Space.Side + 12.dp, end = Space.Side, bottom = 16.dp),
                    )
                }
            }
        }
    }
}
