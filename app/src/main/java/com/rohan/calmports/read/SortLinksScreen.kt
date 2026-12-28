package com.rohan.calmports.read

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the last few taps did, so finishing five links reads as finishing something. */
fun tally(done: List<String>): String =
    done.groupingBy { it }.eachCount().entries.joinToString(", ") { (name, n) -> if (n == 1) name else "$name $n" }

private const val ROUND = 5

/** A handful of unsorted links, one at a time: see the post, tap where it goes, the next one appears. */
@Composable
fun SortLinksScreen(vault: Vault, links: List<SavedLink>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Fixed when opened, so a refresh behind this screen never swaps the post being looked at.
    val queue = remember { links }
    var at by remember { mutableIntStateOf(0) }
    var end by remember { mutableIntStateOf(minOf(ROUND, links.size)) }
    var words by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    /** The place each link went, by position. A skipped one is absent. */
    var went by remember { mutableStateOf(emptyMap<Int, String>()) }

    BackHandler(onBack = onClose)

    fun put(mark: String, place: String) {
        if (busy || at >= end) return
        busy = true
        val name = words
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { vault.markLink(queue[at], mark, name) }.getOrDefault(false) }
            notice = if (ok) "" else "Could not save that one. It is still unsorted."
            if (ok) { went = went + (at to place); at++; words = "" }
            busy = false
        }
    }

    fun undo() {
        val last = went.keys.maxOrNull() ?: return
        if (busy) return
        busy = true
        scope.launch {
            val link = queue[last]
            val ok = withContext(Dispatchers.IO) { runCatching { vault.markLink(link, link.mark.ifEmpty { null }, link.title.takeIf { link.named }) }.getOrDefault(false) }
            notice = if (ok) "" else "Could not undo."
            if (ok) { went = went - last; at = last }
            busy = false
        }
    }

    SortLinksContent(
        link = queue.getOrNull(at)?.takeIf { at < end },
        place = "${(at % ROUND) + 1} of ${end - (at / ROUND) * ROUND}",
        went = went.toSortedMap().values.toList(),
        left = queue.size - went.size,
        more = end < queue.size,
        words = words, onWords = { words = it }, notice = notice,
        onPut = { put(it.tag, it.label) },
        onLetGo = { put(Links.LET_GO, "Let go") },
        onSkip = { if (!busy && at < end) { at++; words = "" } },
        onOpen = { url -> notice = if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess) "" else "No app can open this." },
        onUndo = ::undo,
        onMore = { end = minOf(end + ROUND, queue.size) },
        onClose = onClose,
        post = { PostView(it) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortLinksContent(
    link: SavedLink?,
    place: String,
    went: List<String>,
    left: Int,
    more: Boolean,
    words: String,
    onWords: (String) -> Unit,
    notice: String,
    onPut: (LinkGroup) -> Unit,
    onLetGo: () -> Unit,
    onSkip: () -> Unit,
    onOpen: (String) -> Unit,
    onUndo: () -> Unit,
    onMore: () -> Unit,
    onClose: () -> Unit,
    post: @Composable (SavedLink) -> Unit,
) = Screen {
    Header(if (link != null) place else "Done", onBack = onClose) {
        if (went.isNotEmpty()) Action("Undo", onUndo, color = Calm.Quiet)
    }
    if (notice.isNotEmpty()) Note(notice)
    if (link == null) {
        ListRow(if (went.isEmpty()) "Nothing sorted this time" else "Sorted ${went.size}", detail = tally(went).ifEmpty { null })
        Rule()
        ListRow(if (left == 0) "Nothing left to sort" else "$left left for another day", color = Calm.Quiet)
        Row(Modifier.padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Action("Finish", onClose)
            if (more) Action("Five more", onMore, color = Calm.Quiet)
        }
        return@Screen
    }
    Box(Modifier.fillMaxWidth().weight(1f)) { post(link) }
    Rule()
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Input(words, onWords, if (link.named) link.title else "Name it, if you like", Modifier.weight(1f))
        Action("Open", { onOpen(link.url) }, color = Calm.Quiet)
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        LinkGroup.entries.forEach { g -> Action(g.label, { onPut(g) }) }
        Action("Let go", onLetGo, color = Calm.Quiet)
        Action("Skip", onSkip, color = Calm.Quiet)
    }
    Spacer(Modifier.padding(4.dp))
}

/** The post itself in the site's own embed; for anything without one, its name and address. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PostView(link: SavedLink) {
    val html = remember(link.url) { Links.embed(link.url) }
    if (html == null) {
        Column(Modifier.fillMaxSize()) { ListRow(link.name, detail = ReadList.shortUrl(link.url)) }
        return
    }
    androidx.compose.runtime.key(link.url) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        // Taps leave for the real app or browser; this view only ever shows the one post.
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (!request.isForMainFrame) return false
                            val to = request.url
                            if (request.hasGesture() && to.scheme == "https") runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, to)) }
                            return true
                        }

                        // The page drawing the post can be stopped by Android; without this the whole app would close.
                        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                            (view.parent as? android.view.ViewGroup)?.removeView(view)
                            view.destroy()
                            return true
                        }
                    }
                    loadDataWithBaseURL("https://calm-ports.invalid/", html, "text/html", "utf-8", null)
                }
            },
            onRelease = { runCatching { it.destroy() } },
        )
    }
}
