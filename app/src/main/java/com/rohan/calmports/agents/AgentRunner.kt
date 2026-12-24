package com.rohan.calmports.agents

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.Safety
import com.rohan.calmports.service.CalmService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Outcome(val words: String) {
    Ready("Ready. It has a message box"),
    Sent("Sent"),
    Unconfirmed("Tapped Send, but couldn't confirm it. Look in the app before trying again"),
    NoAccess("Screen access is off"),
    Busy("Another test or calm app is open"),
    DidNotOpen("The app didn't come to the front"),
    SignedOut("It looks signed out"),
    NoBox("No message box found"),
    HasDraft("There's already a draft in the box, so it was left alone"),
    WontType("Found the box, but it wouldn't take text"),
    NoSend("Typed the message, but found no Send button. The text was cleared"),
    Left("Stopped, because you left the app"),
    Failed("Something went wrong"),
}

/** [buttons] are the names of controls beside the message box. Nothing from a conversation is kept. */
data class RunResult(
    val outcome: Outcome,
    val sending: Boolean,
    val millis: Long = 0,
    val newChat: Boolean = false,
    val box: String = "",
    val buttons: List<String> = emptyList(),
    val note: String = "",
)

/**
 * Opens one real AI app, finds its message box, and (only for a send) types one fixed test line and taps
 * Send once. It stops if you leave the app, never types over a draft, and never taps Send a second time.
 */
object AgentRunner {
    const val TEST_MESSAGE = "Calm ports test. Please reply with only the word received."

    private const val OPEN_MS = 15_000L
    private const val STEP_MS = 350L
    private const val MAX_NODES = 3_000
    private const val MAX_DEPTH = 80

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _running = MutableStateFlow<Agent?>(null)
    val running: StateFlow<Agent?> = _running.asStateFlow()

    private val _results = MutableStateFlow<Map<Agent, RunResult>>(emptyMap())
    val results: StateFlow<Map<Agent, RunResult>> = _results.asStateFlow()

    fun run(agent: Agent, app: PortedApp, sending: Boolean) {
        val service = CalmService.instance
        if (service == null) return put(agent, RunResult(Outcome.NoAccess, sending))
        if (Safety.blocked(app.packageName)) return put(agent, RunResult(Outcome.Failed, sending))
        if (_running.value != null || !service.beginAgentRun()) return put(agent, RunResult(Outcome.Busy, sending))
        _running.value = agent
        job = scope.launch {
            val started = SystemClock.elapsedRealtime()
            try {
                val result = runCatching { Run(service, app.packageName).go(sending) }.getOrElse {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    RunResult(Outcome.Failed, sending, note = it.javaClass.simpleName)
                }
                put(agent, result.copy(millis = SystemClock.elapsedRealtime() - started))
                if (result.outcome != Outcome.Left) comeBack(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                put(agent, RunResult(Outcome.Left, sending))
                throw e
            } finally {
                service.endAgentRun()
                _running.value = null
            }
        }
    }

    fun cancel() { job?.cancel() }

    private fun put(agent: Agent, result: RunResult) = _results.update { it + (agent to result) }

    private fun comeBack(service: AccessibilityService) {
        runCatching {
            service.startActivity(
                Intent(service, AgentTestActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }

    private class Shot(val seen: List<Seen>, val nodes: List<AccessibilityNodeInfo>)

    private class Run(private val service: AccessibilityService, private val pkg: String) {
        private val density = service.resources.displayMetrics.density

        suspend fun go(sending: Boolean): RunResult {
            val launch = service.packageManager.getLaunchIntentForPackage(pkg)
                ?: return RunResult(Outcome.DidNotOpen, sending)
            service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

            var arrived = false
            var tappedNew = false
            var shot: Shot? = null
            var box: Seen? = null
            var signedOut = 0
            val until = SystemClock.elapsedRealtime() + OPEN_MS
            while (SystemClock.elapsedRealtime() < until) {
                delay(STEP_MS)
                val now = shoot()
                if (now == null) {
                    if (arrived && away()) return RunResult(Outcome.Left, sending, newChat = tappedNew)
                    continue
                }
                arrived = true
                shot = now
                // Seen three times running, so a screen that is still loading isn't mistaken for a sign-in page.
                signedOut = if (ComposeBox.signedOut(now.seen)) signedOut + 1 else 0
                if (signedOut >= 3) return RunResult(Outcome.SignedOut, sending)
                // A fresh chat, so the test line doesn't land in a real conversation.
                val fresh = if (tappedNew) null else ComposeBox.newChat(now.seen)
                if (sending && fresh != null) {
                    tappedNew = now.nodes[fresh.index].performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (tappedNew) { box = null; delay(1_000); continue }
                }
                val found = ComposeBox.box(now.seen)
                if (found != null && box != null) { box = found; break }
                box = found
            }
            if (!arrived) return RunResult(Outcome.DidNotOpen, sending)
            val at = shot
            val target = box
            if (at == null || target == null) return RunResult(Outcome.NoBox, sending, newChat = tappedNew)

            val base = RunResult(
                Outcome.Ready, sending, newChat = tappedNew,
                box = short(target.hint.ifBlank { target.kind }),
                buttons = names(target, at),
            )
            val node = at.nodes[target.index]
            val takesText = node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
            if (!sending) return if (takesText) base else base.copy(outcome = Outcome.WontType)
            if (ComposeBox.draft(target).isNotEmpty()) return base.copy(outcome = Outcome.HasDraft)
            if (away()) return base.copy(outcome = Outcome.Left)
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (!setText(node, TEST_MESSAGE)) return base.copy(outcome = Outcome.WontType)

            var typed = false
            repeat(12) {
                delay(STEP_MS)
                if (away()) return base.copy(outcome = Outcome.Left, note = "The test line may still be in the box")
                val now = shoot() ?: return@repeat
                val live = ComposeBox.box(now.seen) ?: return@repeat
                if (TEST_MESSAGE !in live.text) return@repeat
                typed = true
                val send = ComposeBox.send(live, now.seen, density) ?: return@repeat
                val named = base.copy(buttons = names(live, now))
                if (!now.nodes[send.index].performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return named.copy(outcome = Outcome.Unconfirmed)
                }
                return named.copy(outcome = if (cleared()) Outcome.Sent else Outcome.Unconfirmed)
            }
            val last = shoot()
            val live = last?.let { ComposeBox.box(it.seen) }
            if (last != null && live != null && live.text.trim() == TEST_MESSAGE) setText(last.nodes[live.index], "")
            val names = if (last != null && live != null) names(live, last) else base.buttons
            return base.copy(outcome = if (typed) Outcome.NoSend else Outcome.WontType, buttons = names)
        }

        /** The app empties its own box once a message has gone. */
        private suspend fun cleared(): Boolean {
            repeat(18) {
                delay(STEP_MS)
                val now = shoot() ?: return@repeat
                val live = ComposeBox.box(now.seen) ?: return@repeat
                if (TEST_MESSAGE !in live.text) return true
            }
            return false
        }

        private fun setText(node: AccessibilityNodeInfo, text: String) = node.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )

        private fun names(box: Seen, shot: Shot) = ComposeBox.nearby(box, shot.seen, density)
            .map { ComposeBox.label(it, shot.seen).ifEmpty { it.id.substringAfterLast('/').ifEmpty { "(no name)" } } }
            .map(::short).distinct().take(12)

        /** Long names may be words from a chat, so they are left out. */
        private fun short(s: String) = if (s.length > 28) "(long name)" else s

        private fun front(): AccessibilityNodeInfo? = service.windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
            .maxByOrNull { it.layer }?.root

        /** Another app is really in front. A window that is still changing has no contents yet, and doesn't count. */
        private suspend fun away(): Boolean {
            repeat(3) {
                val now = front()?.packageName?.toString()
                if (now == null || now == pkg) return false
                delay(STEP_MS)
            }
            return true
        }

        private suspend fun shoot(): Shot? = withContext(Dispatchers.Default) {
            val root = front()?.takeIf { it.packageName?.toString() == pkg } ?: return@withContext null
            val seen = ArrayList<Seen>()
            val nodes = ArrayList<AccessibilityNodeInfo>()
            fun walk(n: AccessibilityNodeInfo, depth: Int) {
                if (nodes.size >= MAX_NODES || depth > MAX_DEPTH) return
                val at = nodes.size
                val r = Rect().also(n::getBoundsInScreen)
                nodes.add(n)
                seen.add(
                    Seen(
                        index = at, end = at + 1,
                        id = n.viewIdResourceName.orEmpty(),
                        kind = n.className?.toString()?.substringAfterLast('.').orEmpty(),
                        text = if (n.isPassword) "" else n.text?.toString().orEmpty(),
                        description = n.contentDescription?.toString().orEmpty(),
                        hint = n.hintText?.toString().orEmpty(),
                        showingHint = n.isShowingHintText,
                        editable = n.isEditable, clickable = n.isClickable, enabled = n.isEnabled,
                        visible = n.isVisibleToUser, password = n.isPassword,
                        left = r.left, top = r.top, right = r.right, bottom = r.bottom,
                    ),
                )
                for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
                seen[at] = seen[at].copy(end = nodes.size)
            }
            walk(root, 0)
            Shot(seen, nodes)
        }
    }
}
