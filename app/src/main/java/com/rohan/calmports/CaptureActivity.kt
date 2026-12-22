package com.rohan.calmports

import android.content.Intent
import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.compose.runtime.LaunchedEffect
import com.rohan.calmports.home.ActionParser
import com.rohan.calmports.home.AssistantHandoff
import com.rohan.calmports.home.QuickAction
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CalmTheme
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultLogic
import com.rohan.calmports.vault.VaultStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Kula's quick capture on the phone: a thought, a link or a list, plus a "why I kept it" line, saved as one
 * new file in the vault's Inbox. Opens from the home screen, the app icon's long-press, or Share in any app.
 */
class CaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val shared = if (intent?.action == Intent.ACTION_SEND) {
            listOfNotNull(
                intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() },
                intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() },
            ).distinct().joinToString("\n")
        } else ""
        val fromShare = shared.isNotEmpty()
        val startWithVoice = intent?.getBooleanExtra(EXTRA_VOICE, false) == true
        setContent {
            CalmTheme {
                val vault = remember { Vault(applicationContext) }
                var text by remember { mutableStateOf(shared) }
                var why by remember { mutableStateOf("") }
                var labels by remember { mutableStateOf("") }
                var status by remember { mutableStateOf("") }
                var vaultStatus by remember { mutableStateOf(vault.vaultStatus()) }
                val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        vault.remember(uri)
                        vaultStatus = vault.vaultStatus()
                        status = ""
                    }
                }
                var spoken by remember { mutableStateOf(false) }
                fun heard(said: String) {
                    spoken = true
                    // "Hey Google, ..." goes to Google's assistant (lights, thermostat...); anything else is captured.
                    val cmd = ActionParser.parse(said, "")
                    if (cmd is QuickAction.Assistant) {
                        status = if (AssistantHandoff.send(this@CaptureActivity, cmd.command)) { finish(); "" } else "No Google app found to ask."
                    } else text = if (text.isBlank()) said else text.trimEnd() + " " + said
                }
                val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                    if (r.resultCode == Activity.RESULT_OK) {
                        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(::heard)
                    }
                }
                fun listen() {
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak")
                    try { speech.launch(i) } catch (_: ActivityNotFoundException) { status = "No speech recogniser on this phone." }
                }
                LaunchedEffect(Unit) { if (startWithVoice) listen() }
                fun save() {
                    val body = text
                    if (body.isBlank()) { status = "Nothing to save yet"; return }
                    val source = if (fromShare) "calm-ports-share" else if (spoken) "calm-ports-voice" else "calm-ports"
                    val parsedLabels = VaultLogic.parseLabels(labels)
                    lifecycleScope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching {
                                vault.addCaptureResult(body, why.trim(), source, parsedLabels)
                            }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                        }
                        when (r) {
                            SaveResult.Saved -> finish()
                            SaveResult.NoVault -> {
                                vaultStatus = VaultStatus.Missing
                                status = "Choose your Kula folder first."
                            }
                            SaveResult.PermissionLost -> {
                                vaultStatus = VaultStatus.PermissionLost
                                status = "Kula folder permission was lost. Reconnect below."
                            }
                            SaveResult.Conflict -> {
                                status = "Conflict saving capture. Try again."
                            }
                            is SaveResult.IoError -> {
                                status = if (r.message.isNotBlank()) "Could not save: ${r.message}" else "Could not save to Kula."
                            }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().navigationBarsPadding().imePadding().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Cancel", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable { finish() }.padding(vertical = 6.dp))
                        Text("Speak", color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { listen() }.padding(vertical = 6.dp))
                        Text("Save", color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { save() }.padding(vertical = 6.dp))
                    }
                    val kind = remember(text) { if (text.isBlank()) "" else CaptureFormat.guessKind(text.trim()) }
                    Text(if (kind.isEmpty()) "Capture to Kula" else "Capture to Kula  \u00B7  $kind", color = Calm.Quiet, fontSize = 13.sp)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(color = Calm.Text, fontSize = 19.sp),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        decorationBox = { inner ->
                            if (text.isEmpty()) Text("A thought, a link, or a list (- [ ] item)", color = Calm.Quiet, fontSize = 19.sp)
                            inner()
                        },
                    )
                    HorizontalDivider(color = Calm.Line)
                    BasicTextField(
                        value = why,
                        onValueChange = { why = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Calm.Text, fontSize = 16.sp),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (why.isEmpty()) Text("Why keep it? (optional)", color = Calm.Quiet, fontSize = 16.sp)
                            inner()
                        },
                    )
                    HorizontalDivider(color = Calm.Line)
                    BasicTextField(
                        value = labels,
                        onValueChange = { labels = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Calm.Text, fontSize = 16.sp),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (labels.isEmpty()) Text("Labels (comma separated, optional)", color = Calm.Quiet, fontSize = 16.sp)
                            inner()
                        },
                    )
                    if (vaultStatus != VaultStatus.Connected) {
                        val prompt = if (vaultStatus == VaultStatus.PermissionLost) {
                            "Reconnect your Kula folder (permission was lost)"
                        } else {
                            "Choose your Kula folder"
                        }
                        Text(prompt, color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { folder.launch(null) }.padding(vertical = 8.dp))
                    }
                    if (status.isNotEmpty()) Text(status, color = Calm.Quiet, fontSize = 14.sp)
                }
            }
        }
    }

    companion object { const val EXTRA_VOICE = "voice" }
}
