package com.rohan.calmports.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Calm
import java.util.Locale

internal enum class AppGlyph {
    Phone,
    Message,
    Chat,
    Mail,
    Camera,
    Browser,
    Calendar,
    Video,
    Music,
    Photos,
    Maps,
    Clock,
    Drive,
    Notes,
    Calculator,
    Contacts,
    Settings,
    Weather,
    Initial,
}

internal fun appGlyphFor(packageName: String, label: String): AppGlyph {
    val key = "${packageName.lowercase(Locale.ROOT)} ${label.lowercase(Locale.ROOT)}"
    fun has(vararg words: String) = words.any { it in key }
    return when {
        has("whatsapp", "signal", "telegram", "messenger", "discord", "slack", "wechat") -> AppGlyph.Chat
        has("dialer", "telecom", "incallui", " phone", "phone ") || label.equals("phone", ignoreCase = true) -> AppGlyph.Phone
        has("messaging", "mms", "sms", "messages") -> AppGlyph.Message
        has("gmail", "outlook", "proton.mail", "email", "mail", "spark", "thunderbird") -> AppGlyph.Mail
        has("camera") -> AppGlyph.Camera
        has("chrome", "firefox", "browser", "brave", "edge", "duckduckgo", "opera", "vivaldi", "safari") -> AppGlyph.Browser
        has("calendar", "acalendar", "fantastical") -> AppGlyph.Calendar
        has("youtube", "netflix", "twitch", "vlc", "plex", "hulu", "disney", "video") -> AppGlyph.Video
        has("spotify", "music", "tidal", "soundcloud", "audible", "pocketcasts", "podcast") -> AppGlyph.Music
        has("photos", "gallery", "immich") -> AppGlyph.Photos
        has("maps", "waze", "osmand", "navigation") -> AppGlyph.Maps
        has("clock", "alarm", "timer", "deskclock") -> AppGlyph.Clock
        has("apps.docs", "drive", "dropbox", "onedrive", "files", "documentsui", "obsidian", "kula") -> AppGlyph.Drive
        has("keep", "notes", "todo", "tasks", "notion", "evernote") -> AppGlyph.Notes
        has("calculator", "calc") -> AppGlyph.Calculator
        has("contacts") -> AppGlyph.Contacts
        has("settings") -> AppGlyph.Settings
        has("weather") -> AppGlyph.Weather
        else -> AppGlyph.Initial
    }
}

/** Simple monochrome line icon for pinned apps, matching HomeScreen's Canvas stroke style. */
@Composable
internal fun SimpleAppIcon(app: PortedApp, modifier: Modifier = Modifier, tint: Color = Calm.Text) {
    val glyph = appGlyphFor(app.packageName, app.label)
    if (glyph == AppGlyph.Initial) {
        val letter = app.label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(letter, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    } else {
        Canvas(modifier.fillMaxSize()) {
            when (glyph) {
                AppGlyph.Phone -> drawPhone(tint)
                AppGlyph.Message -> drawMessage(tint)
                AppGlyph.Chat -> drawChat(tint)
                AppGlyph.Mail -> drawMail(tint)
                AppGlyph.Camera -> drawCamera(tint)
                AppGlyph.Browser -> drawBrowser(tint)
                AppGlyph.Calendar -> drawCalendar(tint)
                AppGlyph.Video -> drawVideo(tint)
                AppGlyph.Music -> drawMusic(tint)
                AppGlyph.Photos -> drawPhotos(tint)
                AppGlyph.Maps -> drawMaps(tint)
                AppGlyph.Clock -> drawClock(tint)
                AppGlyph.Drive -> drawDrive(tint)
                AppGlyph.Notes -> drawNotes(tint)
                AppGlyph.Calculator -> drawCalculator(tint)
                AppGlyph.Contacts -> drawContacts(tint)
                AppGlyph.Settings -> drawSettings(tint)
                AppGlyph.Weather -> drawWeather(tint)
                AppGlyph.Initial -> Unit
            }
        }
    }
}

private fun DrawScope.s() = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawPhone(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.28f, h * 0.16f)
        lineTo(w * 0.40f, h * 0.32f)
        lineTo(w * 0.30f, h * 0.44f)
        quadraticTo(w * 0.42f, h * 0.62f, w * 0.58f, h * 0.70f)
        lineTo(w * 0.70f, h * 0.60f)
        lineTo(w * 0.84f, h * 0.72f)
        quadraticTo(w * 0.76f, h * 0.86f, w * 0.60f, h * 0.84f)
        quadraticTo(w * 0.22f, h * 0.72f, w * 0.16f, h * 0.36f)
        quadraticTo(w * 0.14f, h * 0.20f, w * 0.28f, h * 0.16f)
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawMessage(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.2f, h * 0.22f)
        lineTo(w * 0.8f, h * 0.22f)
        quadraticTo(w * 0.88f, h * 0.22f, w * 0.88f, h * 0.30f)
        lineTo(w * 0.88f, h * 0.64f)
        quadraticTo(w * 0.88f, h * 0.72f, w * 0.8f, h * 0.72f)
        lineTo(w * 0.42f, h * 0.72f)
        lineTo(w * 0.22f, h * 0.86f)
        lineTo(w * 0.22f, h * 0.72f)
        lineTo(w * 0.2f, h * 0.72f)
        quadraticTo(w * 0.12f, h * 0.72f, w * 0.12f, h * 0.64f)
        lineTo(w * 0.12f, h * 0.30f)
        quadraticTo(w * 0.12f, h * 0.22f, w * 0.2f, h * 0.22f)
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawChat(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.5f, h * 0.14f)
        cubicTo(w * 0.74f, h * 0.14f, w * 0.86f, h * 0.30f, w * 0.86f, h * 0.49f)
        cubicTo(w * 0.86f, h * 0.68f, w * 0.72f, h * 0.82f, w * 0.50f, h * 0.82f)
        quadraticTo(w * 0.41f, h * 0.82f, w * 0.34f, h * 0.79f)
        lineTo(w * 0.16f, h * 0.86f)
        lineTo(w * 0.21f, h * 0.68f)
        cubicTo(w * 0.16f, h * 0.62f, w * 0.14f, h * 0.56f, w * 0.14f, h * 0.49f)
        cubicTo(w * 0.14f, h * 0.30f, w * 0.26f, h * 0.14f, w * 0.5f, h * 0.14f)
    }
    drawPath(p, c, style = st)
    drawLine(c, Offset(w * 0.34f, h * 0.48f), Offset(w * 0.66f, h * 0.48f), st.width, StrokeCap.Round)
}

private fun DrawScope.drawMail(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.56f), CornerRadius(w * 0.1f), style = st)
    val p = Path().apply {
        moveTo(w * 0.14f, h * 0.26f)
        lineTo(w * 0.50f, h * 0.54f)
        lineTo(w * 0.86f, h * 0.26f)
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawCamera(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.12f, h * 0.28f), Size(w * 0.76f, h * 0.54f), CornerRadius(w * 0.12f), style = st)
    drawLine(c, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.40f, h * 0.18f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.40f, h * 0.18f), Offset(w * 0.60f, h * 0.18f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.60f, h * 0.18f), Offset(w * 0.66f, h * 0.28f), st.width, StrokeCap.Round)
    drawCircle(c, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.55f), style = st)
}

private fun DrawScope.drawBrowser(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawCircle(c, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = st)
    drawOval(c, Offset(w * 0.34f, h * 0.14f), Size(w * 0.32f, h * 0.72f), style = st)
    drawLine(c, Offset(w * 0.14f, h * 0.5f), Offset(w * 0.86f, h * 0.5f), st.width)
}

private fun DrawScope.drawCalendar(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.64f), CornerRadius(w * 0.1f), style = st)
    drawLine(c, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), st.width)
    drawLine(c, Offset(w * 0.34f, h * 0.12f), Offset(w * 0.34f, h * 0.28f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.66f, h * 0.12f), Offset(w * 0.66f, h * 0.28f), st.width, StrokeCap.Round)
}

private fun DrawScope.drawVideo(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.56f), CornerRadius(w * 0.14f), style = st)
    val p = Path().apply {
        moveTo(w * 0.43f, h * 0.36f)
        lineTo(w * 0.65f, h * 0.50f)
        lineTo(w * 0.43f, h * 0.64f)
        close()
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawMusic(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawLine(c, Offset(w * 0.42f, h * 0.70f), Offset(w * 0.42f, h * 0.24f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.76f, h * 0.62f), Offset(w * 0.76f, h * 0.16f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.42f, h * 0.24f), Offset(w * 0.76f, h * 0.16f), st.width, StrokeCap.Round)
    drawCircle(c, radius = w * 0.11f, center = Offset(w * 0.31f, h * 0.72f), style = st)
    drawCircle(c, radius = w * 0.11f, center = Offset(w * 0.65f, h * 0.64f), style = st)
}

private fun DrawScope.drawPhotos(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.64f), CornerRadius(w * 0.1f), style = st)
    drawCircle(c, radius = w * 0.07f, center = Offset(w * 0.34f, h * 0.38f), style = st)
    val p = Path().apply {
        moveTo(w * 0.18f, h * 0.74f)
        lineTo(w * 0.44f, h * 0.50f)
        lineTo(w * 0.58f, h * 0.64f)
        lineTo(w * 0.70f, h * 0.52f)
        lineTo(w * 0.84f, h * 0.70f)
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawMaps(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.5f, h * 0.86f)
        cubicTo(w * 0.22f, h * 0.62f, w * 0.20f, h * 0.42f, w * 0.20f, h * 0.38f)
        cubicTo(w * 0.20f, h * 0.22f, w * 0.34f, h * 0.12f, w * 0.5f, h * 0.12f)
        cubicTo(w * 0.66f, h * 0.12f, w * 0.80f, h * 0.22f, w * 0.80f, h * 0.38f)
        cubicTo(w * 0.80f, h * 0.42f, w * 0.78f, h * 0.62f, w * 0.5f, h * 0.86f)
    }
    drawPath(p, c, style = st)
    drawCircle(c, radius = w * 0.10f, center = Offset(w * 0.5f, h * 0.39f), style = st)
}

private fun DrawScope.drawClock(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawCircle(c, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = st)
    drawLine(c, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.5f, h * 0.28f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.66f, h * 0.58f), st.width, StrokeCap.Round)
}

private fun DrawScope.drawDrive(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.14f, h * 0.26f)
        lineTo(w * 0.40f, h * 0.26f)
        lineTo(w * 0.48f, h * 0.36f)
        lineTo(w * 0.86f, h * 0.36f)
        lineTo(w * 0.86f, h * 0.78f)
        lineTo(w * 0.14f, h * 0.78f)
        close()
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawNotes(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), CornerRadius(w * 0.12f), style = st)
    drawLine(c, Offset(w * 0.34f, h * 0.36f), Offset(w * 0.66f, h * 0.36f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.54f), Offset(w * 0.66f, h * 0.54f), st.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.52f, h * 0.72f), st.width, StrokeCap.Round)
}

private fun DrawScope.drawCalculator(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawRoundRect(c, Offset(w * 0.20f, h * 0.12f), Size(w * 0.60f, h * 0.76f), CornerRadius(w * 0.1f), style = st)
    drawLine(c, Offset(w * 0.32f, h * 0.32f), Offset(w * 0.68f, h * 0.32f), st.width, StrokeCap.Round)
    listOf(0.52f, 0.70f).forEach { y ->
        listOf(0.36f, 0.64f).forEach { x ->
            drawCircle(c, radius = w * 0.045f, center = Offset(w * x, h * y))
        }
    }
}

private fun DrawScope.drawContacts(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawCircle(c, radius = w * 0.15f, center = Offset(w * 0.5f, h * 0.32f), style = st)
    val p = Path().apply {
        moveTo(w * 0.20f, h * 0.82f)
        cubicTo(w * 0.20f, h * 0.60f, w * 0.80f, h * 0.60f, w * 0.80f, h * 0.82f)
    }
    drawPath(p, c, style = st)
}

private fun DrawScope.drawSettings(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    drawCircle(c, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.5f), style = st)
    drawCircle(c, radius = w * 0.32f, center = Offset(w * 0.5f, h * 0.5f), style = st)
}

private fun DrawScope.drawWeather(c: Color) {
    val w = size.width; val h = size.height; val st = s()
    val p = Path().apply {
        moveTo(w * 0.26f, h * 0.68f)
        lineTo(w * 0.74f, h * 0.68f)
        cubicTo(w * 0.88f, h * 0.68f, w * 0.88f, h * 0.44f, w * 0.72f, h * 0.44f)
        cubicTo(w * 0.70f, h * 0.24f, w * 0.42f, h * 0.22f, w * 0.38f, h * 0.40f)
        cubicTo(w * 0.18f, h * 0.38f, w * 0.12f, h * 0.68f, w * 0.26f, h * 0.68f)
    }
    drawPath(p, c, style = st)
}
