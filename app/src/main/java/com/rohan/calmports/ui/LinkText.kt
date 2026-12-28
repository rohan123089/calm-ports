package com.rohan.calmports.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow

/** How a tapped link is opened. Null opens it straight away; a calm app sets its own, to step aside properly. */
val LocalOpenLink = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Hands a link to whichever app opens it on this phone. False when none can. */
fun startLink(context: Context, url: String): Boolean = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

@Composable
fun rememberOpenLink(): (String) -> Unit {
    val own = LocalOpenLink.current
    val context = LocalContext.current
    return remember(own, context) {
        own ?: { url -> if (!startLink(context, url)) Toast.makeText(context, "No app can open that link.", Toast.LENGTH_SHORT).show() }
    }
}

/** Words whose web addresses are underlined and open when tapped. A tap anywhere else goes to the row behind them. */
@Composable
fun LinkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.Row,
    color: Color = Calm.Text,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    /** Also link addresses written without https:// or www. */
    bare: Boolean = true,
) {
    val found = remember(text, bare) { LinkFinder.find(text, bare) }
    if (found.isEmpty()) {
        Text(text, modifier, style = style, color = color, fontWeight = fontWeight, maxLines = maxLines, overflow = overflow)
        return
    }
    val open = rememberOpenLink()
    val words = remember(text, found, open) {
        buildAnnotatedString {
            append(text)
            found.forEach { link ->
                addLink(LinkAnnotation.Clickable(link.url, UNDERLINED) { open(link.url) }, link.start, link.end)
            }
        }
    }
    Text(words, modifier, style = style, color = color, fontWeight = fontWeight, maxLines = maxLines, overflow = overflow)
}

private val UNDERLINED = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
