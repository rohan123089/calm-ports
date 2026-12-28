package com.rohan.calmports.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A full screen: black, clear of the status bar, navigation bar and keyboard. With [keyboard] off it runs on under the
 * keyboard, so nothing has to be laid out again on every frame while the keyboard slides. [whole] is around the black too.
 */
@Composable
fun Screen(
    modifier: Modifier = Modifier,
    edges: Modifier = Modifier,
    whole: Modifier = Modifier,
    keyboard: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clear = if (keyboard) Modifier.safeDrawingPadding() else Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
    // [edges] reaches under the system bars too, for swipes that start at the very edge.
    Column(whole.fillMaxSize().background(Calm.Black).then(edges).then(clear).then(modifier), content = content)
}

/** The same header everywhere: optional Back, the title, then up to a couple of actions. */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Space.Side),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (onBack != null) Action("Back", onBack, color = Calm.Quiet)
        Text(
            title,
            style = Type.Title,
            color = Calm.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/** A word you can tap, with a finger-sized target around it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Action(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Calm.Text,
    style: TextStyle = Type.Row,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    align: Alignment = Alignment.CenterStart,
) {
    Box(
        modifier.heightIn(min = Space.Touch).widthIn(min = Space.Touch)
            .combinedClickable(enabled = enabled, role = Role.Button, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = align,
    ) {
        Text(label, style = style, color = if (enabled) color else Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One of a few options side by side: filled when it is the one in use. [says] is read aloud instead of a short [label]. */
@Composable
fun Choice(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, says: String? = null) {
    val fill by animateColorAsState(if (on) Calm.Text else Calm.Black, tween(160), label = "choice fill")
    val ink by animateColorAsState(if (on) Calm.Black else Calm.Text, tween(160), label = "choice ink")
    Box(
        modifier.heightIn(min = Space.Touch).widthIn(min = 40.dp).background(fill)
            .border(1.dp, if (on) Calm.Text else Calm.Quiet)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = on; if (says != null) contentDescription = says },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.Detail, color = ink, maxLines = 1, modifier = Modifier.padding(horizontal = if (says == null) 14.dp else 0.dp))
    }
}

/** One line of a list: title, an optional quieter line under it, an optional short note on the right. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    trailing: String? = null,
    color: Color = Calm.Text,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    titleLines: Int = Int.MAX_VALUE,
    /** Off where the row itself opens the link, or shows only part of the words. */
    links: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val tap = if (onClick == null && onLongClick == null) Modifier else Modifier.combinedClickable(
        enabled = enabled, onLongClick = onLongClick, onClick = { onClick?.invoke() },
    )
    Row(
        modifier.fillMaxWidth().heightIn(min = Space.Touch).then(tap).padding(horizontal = Space.Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            if (links) {
                // Only full addresses here: a row can be named after a site, and a tap on its name is for the row.
                LinkText(title, style = Type.Row, color = color, maxLines = titleLines, overflow = TextOverflow.Ellipsis, bare = false)
                if (!detail.isNullOrEmpty()) LinkText(detail, style = Type.Detail, color = Calm.Quiet, bare = false)
            } else {
                Text(title, style = Type.Row, color = color, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrEmpty()) Text(detail, style = Type.Detail, color = Calm.Quiet)
            }
        }
        if (!trailing.isNullOrEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(trailing, style = Type.Detail, color = Calm.Quiet)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(
        text.uppercase(),
        style = Type.Label,
        color = Calm.Quiet,
        modifier = modifier.padding(start = Space.Side, end = Space.Side, top = 20.dp, bottom = 4.dp),
    )

/** Explanatory words. Only a link in them can be tapped. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) =
    LinkText(text, style = Type.Detail, color = Calm.Quiet, modifier = modifier.padding(horizontal = Space.Side, vertical = 8.dp))

@Composable
fun Rule() = HorizontalDivider(color = Calm.Line)

/** A drawn tick box: filled when on. */
@Composable
fun CheckBox(on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val ink = if (enabled) Calm.Text else Calm.Quiet
    Box(
        modifier.size(18.dp).border(1.5.dp, if (on) ink else Calm.Quiet).background(if (on) ink else Color.Transparent),
    )
}

@Composable
fun CheckRow(label: String, on: Boolean, onToggle: () -> Unit, enabled: Boolean = true, detail: String? = null) =
    ListRow(
        label, detail = detail, color = if (enabled) Calm.Text else Calm.Quiet, enabled = enabled, onClick = onToggle,
        leading = { CheckBox(on, enabled = enabled) },
    )

/** A text field with a hint and an optional quiet underline. */
@Composable
fun Input(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    underline: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    Column(modifier.fillMaxWidth()) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = Type.Row.copy(color = if (enabled) Calm.Text else Calm.Quiet),
            cursorBrush = SolidColor(Calm.Text),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            modifier = Modifier.fillMaxWidth().heightIn(min = Space.Touch),
            decorationBox = { inner ->
                Box(Modifier.padding(vertical = 12.dp)) {
                    if (value.isEmpty()) Text(hint, style = Type.Row, color = Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        if (underline) Rule()
    }
}
