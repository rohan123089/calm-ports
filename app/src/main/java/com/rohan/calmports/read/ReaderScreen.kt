package com.rohan.calmports.read

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something to read, and where it came from. */
data class Reading(val title: String, val detail: String, val body: String)

private val Prose = TextStyle(fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 30.sp)

/** One saved page, clean: only its words. Kept in the vault, so it opens with no signal, and it remembers your place. */
@Composable
fun ReaderScreen(vault: Vault, titles: LinkTitles, link: SavedLink, onDone: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val places = remember { context.getSharedPreferences("calm_places", Context.MODE_PRIVATE) }
    val id = remember(link.url) { Links.key(link.url) }
    var reading by remember { mutableStateOf<Reading?>(null) }
    var loading by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf("") }
    val at = rememberLazyListState(places.getInt(id, 0))

    BackHandler(onBack = onClose)
    LaunchedEffect(link.url) {
        reading = withContext(Dispatchers.IO) { runCatching { titles.reading(link) }.getOrNull() }
        loading = false
    }
    DisposableEffect(link.url) {
        onDispose { if (reading != null) places.edit().putInt(id, at.firstVisibleItemIndex).apply() }
    }

    ReaderContent(
        reading, loading, link.name, notice, at, onClose,
        onOriginal = { notice = if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) }.isSuccess) "" else "No app can open this." },
        onDone = { places.edit().remove(id).apply(); onDone() },
    )
}

@Composable
fun ReaderContent(
    reading: Reading?,
    loading: Boolean,
    name: String,
    notice: String,
    at: LazyListState,
    onClose: () -> Unit,
    onOriginal: () -> Unit,
    onDone: () -> Unit,
) = Screen {
    Header("", onBack = onClose) { Action("Original", onOriginal, color = Calm.Quiet); Action("Done", onDone) }
    if (notice.isNotEmpty()) Note(notice)
    if (reading == null) {
        Text(name, style = Type.Title, color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side, vertical = 12.dp))
        Note(if (loading) "Getting the page…" else "This page didn't give up its text. Open the original to read it there.")
        return@Screen
    }
    val parts = remember(reading.body) { reading.body.split(Regex("\\n\\s*\\n|\\n(?=[-*#>] |#{2,6} |\\d+\\. )")).map { it.trim() }.filter { it.isNotEmpty() } }
    LazyColumn(Modifier.fillMaxSize(), state = at) {
        item {
            Text(reading.title, style = Type.Title.copy(fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 36.sp), color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side, vertical = 8.dp))
            if (reading.detail.isNotEmpty()) Note(reading.detail, Modifier.padding(bottom = 12.dp))
        }
        items(parts) { Block(it) }
        item { Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { Action("Done", onDone); Action("Original", onOriginal, color = Calm.Quiet) } }
    }
}

@Composable
private fun Block(text: String) {
    val side = Modifier.padding(horizontal = Space.Side)
    val heading = Regex("^#{1,6}\\s+").find(text)
    val bullet = Regex("^[-*•]\\s+").find(text)
    when {
        heading != null -> Text(marked(text.drop(heading.value.length)), style = Type.Row.copy(fontWeight = FontWeight.SemiBold), color = Calm.Text, modifier = side.padding(top = 20.dp, bottom = 6.dp))
        bullet != null -> Row(side.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("–", style = Prose, color = Calm.Quiet)
            Text(marked(text.drop(bullet.value.length)), style = Prose, color = Calm.Text)
        }
        text.startsWith("> ") -> Text(marked(text.drop(2)), style = Prose, color = Calm.Quiet, modifier = side.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
        else -> Text(marked(text), style = Prose, color = Calm.Text, modifier = side.padding(vertical = 8.dp))
    }
}

private val INLINE = Regex("\\[([^\\]]+)]\\((https?://[^\\s)]+)\\)|\\*\\*([^*]+)\\*\\*")

/** Bold and links, which is all a saved page or a read reel uses. Anything else shows as written. */
private fun marked(text: String) = buildAnnotatedString {
    var from = 0
    for (m in INLINE.findAll(text)) {
        append(text.substring(from, m.range.first))
        if (m.groupValues[2].isNotEmpty()) {
            withLink(LinkAnnotation.Url(m.groupValues[2], TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) { append(m.groupValues[1].replace("**", "")) }
        } else withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(m.groupValues[3]) }
        from = m.range.last + 1
    }
    append(text.substring(from))
}
