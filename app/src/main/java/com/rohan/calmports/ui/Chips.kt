package com.rohan.calmports.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A label to switch on or off. A [likely] one has a brighter outline, so a suggestion stands out without being chosen for you. */
@Composable
fun Chip(label: String, on: Boolean, likely: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Calm.Text else Color.Transparent, tween(180), label = "chip fill")
    val ink by animateColorAsState(if (on) Calm.Black else if (likely) Calm.Text else Calm.Quiet, tween(180), label = "chip ink")
    val line by animateColorAsState(if (on || likely) Calm.Quiet else Color(0xFF2E2E2E), tween(180), label = "chip line")
    val shape = RoundedCornerShape(18.dp)
    // The space around it can be tapped too.
    Box(Modifier.heightIn(min = Space.Touch).clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }, contentAlignment = Alignment.Center) {
        Text(
            label, style = Type.Detail, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clip(shape).background(fill).border(1.dp, line, shape).padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}
