package com.rohan.calmports.days

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.tapOrHold
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type

interface DayActions {
    fun start() {}
    fun noThanks() {}
    fun answer(answer: Answer) {}
    /** Opens the page of saved days. */
    fun open() {}
    fun eveningHoldStart(date: String) {}
    fun eveningHoldEnd() {}
    fun eveningType(date: String) {}
    fun eveningSkip(date: String) {}
    fun stepDone(step: DayCard.Now) {}
    fun stepSkip(step: DayCard.Now) {}
}

/** The one card on Home about your day. It comes and goes by fading, never by jumping. */
@Composable
fun DayCardView(card: DayCard?, act: DayActions) {
    AnimatedContent(
        targetState = card,
        transitionSpec = { (fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(140))) using SizeTransform { _, _ -> tween(260) } },
        // Only the words changing, such as "Free until", is not a new card.
        contentKey = { if (it is DayCard.Now) it.date to it.at else it?.javaClass },
        label = "day",
    ) { c ->
        when (c) {
            null -> Spacer(Modifier.fillMaxWidth().height(0.dp))
            DayCard.Offer -> Card("See how your days really go?", "Saves which apps you use and your calendar, on this phone only") {
                Action("Start", act::start, style = Type.Detail)
                Action("No thanks", act::noThanks, color = Calm.Quiet, style = Type.Detail)
            }
            is DayCard.Ask -> Card(c.line, c.detail) {
                Action("Yes", { act.answer(Answer.Yes) }, style = Type.Detail)
                Action("Something else", { act.answer(Answer.Else) }, style = Type.Detail)
                Action("Not now", { act.answer(Answer.NotNow) }, color = Calm.Quiet, style = Type.Detail)
            }
            is DayCard.Held -> Box(
                Modifier.fillMaxWidth().heightIn(min = Space.Touch).clickable(onClick = act::open).padding(horizontal = Space.Side),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("Today: ${c.title}", style = Type.Row, color = Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            is DayCard.Now -> Card("${c.label}: ${c.text}", "", lines = 5) {
                Action("Done", { act.stepDone(c) }, style = Type.Detail)
                Action("Skip", { act.stepSkip(c) }, color = Calm.Quiet, style = Type.Detail)
            }
            is DayCard.Evening -> Card(if (c.yesterday) "What did yesterday actually go to?" else "What did today actually go to?", "") {
                Hold("Hold to say it", { act.eveningType(c.date) }, { act.eveningHoldStart(c.date) }, act::eveningHoldEnd)
                Action("Type it", { act.eveningType(c.date) }, style = Type.Detail)
                Action("Skip", { act.eveningSkip(c.date) }, color = Calm.Quiet, style = Type.Detail)
            }
        }
    }
}

@Composable
private fun Card(title: String, detail: String, lines: Int = 3, buttons: @Composable () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 6.dp).clip(shape)
            .background(Color(0xFF0E0E0E)).border(1.dp, Color(0xFF2B2B2B), shape).padding(start = 14.dp, end = 14.dp, top = 12.dp),
    ) {
        Text(title, style = Type.Row, color = Calm.Text, maxLines = lines, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, style = Type.Detail, color = Calm.Quiet)
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { buttons() }
    }
}

@Composable
private fun Hold(label: String, onTap: () -> Unit, onStart: () -> Unit, onEnd: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    Box(
        Modifier.heightIn(min = Space.Touch)
            .semantics(mergeDescendants = true) { role = Role.Button; onClick { tap(); true } }
            .tapOrHold(label, { tap() }, { start() }, { end() }),
        contentAlignment = Alignment.CenterStart,
    ) { Text(label, style = Type.Detail, color = Calm.Text, maxLines = 1) }
}
