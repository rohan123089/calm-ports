package com.rohan.calmports.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.home.stroke

/** Choices in equal parts across the screen. */
@Composable
fun ActionBar(height: Dp = 52.dp, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().height(height).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
fun RowScope.BarButton(label: String, onClick: () -> Unit) =
    Box(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, style = Type.Detail.copy(fontSize = 15.sp), color = Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** Something set apart from the page. The outline brightens while it is the one being dealt with. */
@Composable
fun RaisedCard(on: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val line by animateColorAsState(if (on) Calm.Text else Color(0xFF262626), tween(200), label = "card outline")
    Column(modifier.fillMaxWidth().clip(shape).background(Color(0xFF161616)).border(1.dp, line, shape).animateContentSize(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)), content = content)
}

/** What can be done with a card, along its own bottom edge. */
@Composable
fun CardActions(actions: List<Pair<String, () -> Unit>>) = Column {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF262626)))
    Row(Modifier.fillMaxWidth().height(Space.Touch), verticalAlignment = Alignment.CenterVertically) {
        actions.forEachIndexed { i, (label, onClick) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF262626)))
            BarButton(label, onClick)
        }
    }
}

@Composable
fun LineIcon(color: Color, draw: DrawScope.(Color) -> Unit) = Canvas(Modifier.size(20.dp)) { draw(color) }

/** Points in tenths of the icon, joined up. */
private fun DrawScope.line(c: Color, close: Boolean, vararg p: Float) = drawPath(
    Path().apply {
        for (i in p.indices step 2) { val x = p[i] / 10 * size.width; val y = p[i + 1] / 10 * size.height; if (i == 0) moveTo(x, y) else lineTo(x, y) }
        if (close) close()
    },
    c, style = stroke(),
)
internal fun DrawScope.drawKeep(c: Color) = line(c, true, 2.4f, 1f, 7.6f, 1f, 7.6f, 9f, 5f, 6.8f, 2.4f, 9f)
internal fun DrawScope.drawBook(c: Color) {
    line(c, true, 5f, 2.8f, 3.6f, 1.9f, .8f, 1.9f, .8f, 7.8f, 3.6f, 7.8f, 5f, 8.7f, 6.4f, 7.8f, 9.2f, 7.8f, 9.2f, 1.9f, 6.4f, 1.9f)
    line(c, false, 5f, 2.8f, 5f, 8.5f)
}
/** A sheet with its corner turned up. */
internal fun DrawScope.drawNote(c: Color) {
    line(c, true, 1.2f, 1.2f, 8.8f, 1.2f, 8.8f, 6f, 6f, 8.8f, 1.2f, 8.8f)
    line(c, false, 8.6f, 6f, 6f, 6f, 6f, 8.6f)
}
/** A page with writing on it. */
internal fun DrawScope.drawFile(c: Color) {
    line(c, true, 1.9f, .8f, 5.8f, .8f, 8.1f, 3.1f, 8.1f, 9.2f, 1.9f, 9.2f)
    line(c, false, 3.7f, 5.1f, 6.3f, 5.1f)
    line(c, false, 3.7f, 7f, 6.3f, 7f)
}
/** A paper plane. */
internal fun DrawScope.drawSend(c: Color) {
    line(c, true, 9f, 1f, 6.2f, 9f, 4.4f, 5.6f, 1f, 3.8f)
    line(c, false, 9f, 1f, 4.4f, 5.6f)
}
/** Two links of a chain. */
internal fun DrawScope.drawLink(c: Color) {
    line(c, false, 4.1f, 3.1f, 1.9f, 3.1f, .8f, 4.2f, .8f, 5.8f, 1.9f, 6.9f, 4.1f, 6.9f)
    line(c, false, 5.9f, 3.1f, 8.1f, 3.1f, 9.2f, 4.2f, 9.2f, 5.8f, 8.1f, 6.9f, 5.9f, 6.9f)
    line(c, false, 3.4f, 5f, 6.6f, 5f)
}
