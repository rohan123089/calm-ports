package com.rohan.calmports

import androidx.compose.runtime.CompositionLocalProvider
import com.rohan.calmports.ui.LocalFinish
import com.rohan.calmports.home.LearnedWords
import com.rohan.calmports.ui.WordField
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.rohan.calmports.home.ActionParser
import com.rohan.calmports.home.AssistantHandoff
import com.rohan.calmports.home.QuickAction
import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CalmTheme
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultLogic
import com.rohan.calmports.vault.VaultStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class CaptureMode(val label: String) {
    Note("Note"),
    Todo("To Do"),
    Read("Read"),
    Memo("Memo"),
}

private val CaptureCardBg = Color(0xFF0E0E0E)
private val CaptureBtnBg = Color(0xFF171717)
private val CaptureBorder = Color(0xFF2B2B2B)

/**
 * Kula's calm quick capture on the phone: Note, To Do (with Kula list picker), Read, or Voice Memo
 * (records `.m4a` audio saved locally into Kula `Inbox/Audio/` plus optional transcript note).
 */
@OptIn(ExperimentalLayoutApi::class)
class CaptureActivity : ComponentActivity() {
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var tempAudioFile: File? = null

    private fun stopRecorder() {
        recorder?.let { r ->
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        recorder = null
    }

    private fun stopPlayer() {
        player?.let { p ->
            runCatching { p.stop() }
            runCatching { p.release() }
        }
        player = null
    }

    private fun discardTempAudio() {
        stopPlayer()
        tempAudioFile?.let { runCatching { it.delete() } }
        tempAudioFile = null
    }

    override fun onStop() {
        stopPlayer()
        super.onStop()
    }

    override fun onDestroy() {
        stopRecorder()
        discardTempAudio()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val shared = if (intent?.action == Intent.ACTION_SEND) {
            listOfNotNull(
                intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() },
                intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() },
            ).distinct().joinToString("\n")
        } else ""
        val fromShare = shared.isNotEmpty()
        val startWithVoice = intent?.getBooleanExtra(EXTRA_VOICE, false) == true
        val initialMode = when {
            startWithVoice -> CaptureMode.Memo
            intent?.getStringExtra(EXTRA_MODE) == MODE_TODO -> CaptureMode.Todo
            intent?.getStringExtra(EXTRA_MODE) == MODE_READ -> CaptureMode.Read
            else -> CaptureMode.Note
        }

        LearnedWords.start(this)
        setContent {
            val words = LearnedWords.words
            val writing = LearnedWords.on
            val finish = remember(words, writing) { { t: String -> if (writing) words.rest(t) else "" } }
            CalmTheme { CompositionLocalProvider(LocalFinish provides finish) {
                val vault = remember { Vault(applicationContext) }
                var mode by remember { mutableStateOf(initialMode) }
                var text by remember { mutableStateOf(shared) }
                var why by remember { mutableStateOf("") }
                var labels by remember { mutableStateOf("") }
                var showDetails by remember { mutableStateOf(false) }
                var todoDue by remember { mutableStateOf(TodoFormat.today()) }
                var todoLists by remember { mutableStateOf<List<TodoFormat.ListDef>>(emptyList()) }
                var selectedListId by remember { mutableStateOf("") }
                var status by remember { mutableStateOf("") }
                var vaultStatus by remember { mutableStateOf(vault.vaultStatus()) }

                var recording by remember { mutableStateOf(false) }
                var playing by remember { mutableStateOf(false) }
                var recordedSeconds by remember { mutableIntStateOf(0) }
                var hasAudio by remember { mutableStateOf(false) }
                val levels = remember { mutableStateListOf<Float>().apply { repeat(12) { add(0.15f) } } }

                var micGranted by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(this@CaptureActivity, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED,
                    )
                }

                // Load Kula to-do lists whenever connected.
                LaunchedEffect(vaultStatus) {
                    if (vaultStatus == VaultStatus.Connected) {
                        val state = withContext(Dispatchers.IO) {
                            runCatching { vault.todoLists() }.getOrNull()
                        }
                        todoLists = state?.lists.orEmpty()
                    }
                }

                // Poll recording amplitude + elapsed seconds while recording.
                LaunchedEffect(recording) {
                    if (!recording) return@LaunchedEffect
                    val startedAt = System.currentTimeMillis()
                    while (recording) {
                        recordedSeconds = ((System.currentTimeMillis() - startedAt) / 1000L).toInt()
                        val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                        val norm = (amp / 18_000f).coerceIn(0.12f, 1f)
                        if (levels.size >= 12) levels.removeAt(0)
                        levels.add(norm)
                        delay(100)
                    }
                }

                fun beginRecording() {
                    stopPlayer()
                    playing = false
                    discardTempAudio()
                    val file = File(cacheDir, "calm-memo-${System.currentTimeMillis()}.m4a")
                    val started = runCatching {
                        MediaRecorder(this@CaptureActivity).apply {
                            setAudioSource(MediaRecorder.AudioSource.MIC)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            setAudioEncodingBitRate(96_000)
                            setAudioSamplingRate(44_100)
                            setOutputFile(file.absolutePath)
                            prepare()
                            start()
                        }
                    }.getOrNull()
                    if (started != null) {
                        recorder = started
                        tempAudioFile = file
                        recordedSeconds = 0
                        hasAudio = false
                        recording = true
                        status = ""
                    } else {
                        runCatching { file.delete() }
                        status = "Could not start recording."
                    }
                }

                fun finishRecording() {
                    stopRecorder()
                    recording = false
                    val f = tempAudioFile
                    hasAudio = f != null && f.exists() && f.length() > 0L
                }

                fun togglePlay() {
                    if (playing) {
                        stopPlayer()
                        playing = false
                        return
                    }
                    val f = tempAudioFile ?: return
                    if (!f.exists()) return
                    val mp = runCatching {
                        MediaPlayer().apply {
                            setDataSource(f.absolutePath)
                            setOnCompletionListener {
                                stopPlayer()
                                playing = false
                            }
                            prepare()
                            start()
                        }
                    }.getOrNull()
                    if (mp != null) {
                        player = mp
                        playing = true
                    } else {
                        status = "Could not play recording."
                    }
                }

                val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    micGranted = granted
                    if (granted) beginRecording()
                    else status = "Microphone permission denied. You can still use Dictate."
                }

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
                    val cmd = ActionParser.parse(said, TodoFormat.today())
                    if (cmd is QuickAction.Assistant) {
                        status = if (AssistantHandoff.send(this@CaptureActivity, cmd.command)) { finish(); "" } else "No Google app found to ask."
                    } else {
                        text = if (text.isBlank()) said else text.trimEnd() + " " + said
                    }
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

                fun onMicTap() {
                    if (recording) {
                        finishRecording()
                    } else if (micGranted) {
                        beginRecording()
                    } else {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                LaunchedEffect(Unit) {
                    if (startWithVoice && micGranted) beginRecording()
                    else if (startWithVoice) micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }

                var saving by remember { mutableStateOf(false) }

                fun save() {
                    if (saving) return
                    if (recording) finishRecording()
                    val body = text.trim()
                    val audioFile = if (mode == CaptureMode.Memo) {
                        tempAudioFile?.takeIf { hasAudio && it.exists() && it.length() > 0L }
                    } else null
                    if (body.isEmpty() && audioFile == null) {
                        status = "Nothing to save yet."
                        return
                    }
                    saving = true
                    val source = if (fromShare) "calm-ports-share" else if (audioFile != null || spoken) "calm-ports-voice" else "calm-ports"
                    val parsedLabels = VaultLogic.parseLabels(labels)
                    lifecycleScope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching {
                                when (mode) {
                                    CaptureMode.Todo -> vault.addTodoLineResult(TodoFormat.newTaskLine(body, todoDue, selectedListId))
                                    CaptureMode.Read -> vault.addToReadResult(body)
                                    CaptureMode.Note, CaptureMode.Memo -> {
                                        val noteBody = if (audioFile != null) {
                                            if (vault.vaultStatus() != VaultStatus.Connected) {
                                                return@withContext if (vault.vaultStatus() == VaultStatus.PermissionLost) {
                                                    SaveResult.PermissionLost
                                                } else {
                                                    SaveResult.NoVault
                                                }
                                            }
                                            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss", Locale.US))
                                            val audioRel = vault.saveAudioToInbox(audioFile, "$stamp-memo")
                                                ?: return@withContext SaveResult.IoError("Could not save audio file.")
                                            val heading = if (body.isNotEmpty()) body else "Voice memo (${formatElapsed(recordedSeconds)})"
                                            "$heading\n\n![[$audioRel]]"
                                        } else {
                                            body
                                        }
                                        vault.addCaptureResult(noteBody, why.trim(), source, parsedLabels)
                                    }
                                }
                            }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                        }
                        saving = false
                        when (r) {
                            SaveResult.Saved -> {
                                if (mode != CaptureMode.Read) LearnedWords.learn(this@CaptureActivity, body)
                                discardTempAudio()
                                finish()
                            }
                            SaveResult.NoVault -> {
                                vaultStatus = VaultStatus.Missing
                                status = "Choose your Kula folder first."
                            }
                            SaveResult.PermissionLost -> {
                                vaultStatus = VaultStatus.PermissionLost
                                status = "Kula folder permission was lost. Reconnect below."
                            }
                            SaveResult.Conflict -> status = "Conflict saving. Try again."
                            is SaveResult.IoError -> status = if (r.message.isNotBlank()) "Could not save: ${r.message}" else "Could not save to Kula."
                        }
                    }
                }

                val canSave = !saving && (text.isNotBlank() || (mode == CaptureMode.Memo && (hasAudio || recording)))

                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Calm.Black)
                        .safeDrawingPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Header: Cancel | primary Save pill
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Cancel",
                            style = Type.Detail,
                            color = Calm.Quiet,
                            modifier = Modifier.clickable {
                                stopRecorder()
                                discardTempAudio()
                                finish()
                            }.padding(vertical = 10.dp, horizontal = 4.dp),
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (canSave) Calm.Text else CaptureBtnBg)
                                .then(if (!canSave) Modifier.border(1.dp, CaptureBorder, RoundedCornerShape(10.dp)) else Modifier)
                                .clickable(onClick = ::save)
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            Text(
                                "Save",
                                style = Type.Detail.copy(fontWeight = FontWeight.SemiBold),
                                color = if (canSave) Calm.Black else Calm.Quiet,
                            )
                        }
                    }

                    // Mode switcher matching Inbox pills
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CaptureMode.values().forEach { m ->
                            val selected = m == mode
                            ModeChip(m.label, selected) {
                                if (recording && m != CaptureMode.Memo) finishRecording()
                                mode = m
                                status = ""
                            }
                        }
                    }

                    if (mode == CaptureMode.Memo) {
                        // Aesthetic calm voice recorder + optional transcript
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CaptureCardBg)
                                .border(1.dp, CaptureBorder, RoundedCornerShape(16.dp))
                                .padding(20.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    when {
                                        recording -> "RECORDING  \u00B7  ${formatElapsed(recordedSeconds)}"
                                        hasAudio -> "SAVED AUDIO  \u00B7  ${formatElapsed(recordedSeconds)}"
                                        else -> "VOICE MEMO TO KULA"
                                    },
                                    style = Type.Label,
                                    color = if (recording) Calm.Text else Calm.Quiet,
                                )

                                // Minimal monochrome waveform bars
                                Row(
                                    Modifier.height(52.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    levels.forEach { lvl ->
                                        val barH = if (recording) (8f + 36f * lvl).dp else if (hasAudio) 14.dp else 8.dp
                                        Box(
                                            Modifier
                                                .width(4.dp)
                                                .height(barH)
                                                .clip(RoundedCornerShape(50))
                                                .background(if (recording) Calm.Text else if (hasAudio) Calm.Quiet else CaptureBorder),
                                        )
                                    }
                                }

                                // Optional note/transcript text area
                                WordField(
                                    value = text,
                                    onValueChange = { text = it; status = "" },
                                    textStyle = TextStyle(color = Calm.Text, fontSize = 16.sp, lineHeight = 22.sp),
                                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                                    decorationBox = { inner ->
                                        if (text.isEmpty()) {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text(
                                                    "Optional title or transcript",
                                                    color = Calm.Quiet,
                                                    fontSize = 15.sp,
                                                )
                                            }
                                        }
                                        inner()
                                    },
                                )

                                if (hasAudio && !recording) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ModeChip(if (playing) "Stop" else "Play", playing) { togglePlay() }
                                        ModeChip("Dictate", false) { listen() }
                                        ModeChip("Delete", false) {
                                            discardTempAudio()
                                            hasAudio = false
                                            recordedSeconds = 0
                                        }
                                    }
                                }

                                // Minimal monochrome Record / Stop orb
                                Box(
                                    Modifier
                                        .size(84.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, if (recording) Calm.Text else CaptureBorder, CircleShape)
                                        .padding(8.dp)
                                        .clip(CircleShape)
                                        .background(Calm.Text)
                                        .clickable { onMicTap() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.size(28.dp)) {
                                        val w = size.width; val h = size.height
                                        if (recording) {
                                            drawRoundRect(Calm.Black, Offset(w * 0.22f, h * 0.22f), Size(w * 0.56f, h * 0.56f), CornerRadius(w * 0.12f))
                                        } else {
                                            val s = Stroke(width = w * 0.095f, cap = StrokeCap.Round)
                                            drawRoundRect(Calm.Black, Offset(w * 0.35f, h * 0.12f), Size(w * 0.30f, h * 0.46f), CornerRadius(w * 0.15f), style = s)
                                            drawArc(Calm.Black, 0f, 180f, false, Offset(w * 0.20f, h * 0.32f), Size(w * 0.60f, h * 0.38f), style = s)
                                            drawLine(Calm.Black, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.88f), s.width, StrokeCap.Round)
                                            drawLine(Calm.Black, Offset(w * 0.34f, h * 0.88f), Offset(w * 0.66f, h * 0.88f), s.width, StrokeCap.Round)
                                        }
                                    }
                                }
                                Text(
                                    when {
                                        recording -> "Tap to stop"
                                        hasAudio -> "Tap to re-record"
                                        else -> "Tap to record (.m4a saved to Kula)"
                                    },
                                    style = Type.Detail,
                                    color = Calm.Quiet,
                                )
                            }
                        }
                    } else {
                        val hint = when (mode) {
                            CaptureMode.Todo -> "What needs doing?"
                            CaptureMode.Read -> "Paste a link or title"
                            else -> "A thought, a link, or a list (- [ ] item)"
                        }
                        val subtitle = when (mode) {
                            CaptureMode.Todo -> "Saves to Kula Todo"
                            CaptureMode.Read -> "Saves to To read"
                            else -> {
                                val kind = if (text.isBlank()) "" else CaptureFormat.guessKind(text.trim())
                                if (kind.isEmpty()) "Saves to your Inbox" else "Saves to your Inbox \u00B7 $kind"
                            }
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CaptureCardBg)
                                .border(1.dp, CaptureBorder, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(subtitle, style = Type.Label, color = Calm.Quiet)
                            WordField(
                                value = text,
                                onValueChange = { text = it; status = "" },
                                textStyle = TextStyle(color = Calm.Text, fontSize = 19.sp, lineHeight = 26.sp),
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                decorationBox = { inner ->
                                    if (text.isEmpty()) Text(hint, color = Calm.Quiet, fontSize = 19.sp)
                                    inner()
                                },
                            )
                            if (mode == CaptureMode.Todo) {
                                val today = TodoFormat.today()
                                val tomorrow = TodoFormat.addDays(today, 1)
                                Text("DUE", style = Type.Label, color = Calm.Quiet)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ModeChip("No day", todoDue.isEmpty()) { todoDue = "" }
                                    ModeChip("Today", todoDue == today) { todoDue = today }
                                    ModeChip("Tomorrow", todoDue == tomorrow) { todoDue = tomorrow }
                                }
                                if (todoLists.isNotEmpty()) {
                                    Text("LIST", style = Type.Label, color = Calm.Quiet)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ModeChip("Default", selectedListId.isEmpty()) { selectedListId = "" }
                                        todoLists.forEach { list ->
                                            ModeChip(list.name, selectedListId == list.id) { selectedListId = list.id }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quiet collapsible metadata for Note / Memo
                    if (mode == CaptureMode.Note || mode == CaptureMode.Memo) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (showDetails) "Hide details" else "+ Details (why, labels)",
                                style = Type.Detail,
                                color = Calm.Quiet,
                                modifier = Modifier.clickable { showDetails = !showDetails }.padding(vertical = 4.dp),
                            )
                            if (mode == CaptureMode.Note) {
                                Text(
                                    "Dictate",
                                    style = Type.Detail,
                                    color = Calm.Text,
                                    modifier = Modifier.clickable { listen() }.padding(vertical = 4.dp),
                                )
                            } else if (!hasAudio && !recording) {
                                Text(
                                    "Dictate only",
                                    style = Type.Detail,
                                    color = Calm.Quiet,
                                    modifier = Modifier.clickable { listen() }.padding(vertical = 4.dp),
                                )
                            }
                        }
                        if (showDetails) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CaptureCardBg)
                                    .border(1.dp, CaptureBorder, RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                WordField(
                                    value = why,
                                    onValueChange = { why = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Calm.Text, fontSize = 15.sp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                                    decorationBox = { inner ->
                                        if (why.isEmpty()) Text("Why keep it? (optional)", color = Calm.Quiet, fontSize = 15.sp)
                                        inner()
                                    },
                                )
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Calm.Line))
                                BasicTextField(
                                    value = labels,
                                    onValueChange = { labels = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Calm.Text, fontSize = 15.sp),
                                    cursorBrush = SolidColor(Calm.Text),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                                    decorationBox = { inner ->
                                        if (labels.isEmpty()) Text("Labels (comma separated)", color = Calm.Quiet, fontSize = 15.sp)
                                        inner()
                                    },
                                )
                            }
                        }
                    }

                    if (vaultStatus != VaultStatus.Connected) {
                        val prompt = if (vaultStatus == VaultStatus.PermissionLost) {
                            "Reconnect your Kula folder (permission was lost)"
                        } else {
                            "Choose your Kula folder"
                        }
                        Text(prompt, color = Calm.Text, style = Type.Detail, modifier = Modifier.clickable { folder.launch(null) }.padding(vertical = 6.dp))
                    }
                    if (status.isNotEmpty()) Text(status, color = Calm.Quiet, style = Type.Detail)
                }
            } }
        }
    }

    companion object {
        const val EXTRA_VOICE = "voice"
        const val EXTRA_MODE = "mode"
        const val MODE_TODO = "todo"
        const val MODE_READ = "read"
    }
}

private fun formatElapsed(seconds: Int): String = "%02d:%02d".format(Locale.US, seconds / 60, seconds % 60)

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) CaptureBtnBg else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, Calm.Text, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            style = Type.Detail.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) Calm.Text else Calm.Quiet,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
