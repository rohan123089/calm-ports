package com.rohan.calmports.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rohan.calmports.apps.AppsActions
import com.rohan.calmports.apps.AppsContent
import com.rohan.calmports.apps.AppsUi
import com.rohan.calmports.calendar.CalendarActions
import com.rohan.calmports.calendar.CalendarContent
import com.rohan.calmports.calendar.CalendarUi
import com.rohan.calmports.home.AgendaGroup
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Dot
import com.rohan.calmports.home.HomeActions
import com.rohan.calmports.home.HomeContent
import com.rohan.calmports.home.HomeUi
import com.rohan.calmports.home.Kind
import com.rohan.calmports.inbox.Group
import com.rohan.calmports.inbox.InboxActions
import com.rohan.calmports.inbox.InboxContent
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.inbox.InboxLogic
import com.rohan.calmports.inbox.InboxUi
import com.rohan.calmports.inbox.Sorting
import com.rohan.calmports.modes.ModesScreen
import com.rohan.calmports.notify.Signal
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.setup.CalmAppsContent
import com.rohan.calmports.setup.CalmOffContent
import com.rohan.calmports.setup.SetupContent
import com.rohan.calmports.setup.Step
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Draws each screen with made-up data into build/screenshots, to check the layout without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent { CalmTheme { content() } }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun app(name: String) = PortedApp(name, name, name.lowercase())
    private val apps = listOf("Camera", "Chrome", "Gmail", "Messages", "Outlook", "Phone", "WhatsApp", "YouTube").map(::app)
    private val today = LocalDate.of(2026, 12, 21)

    private val standup = AgendaItem("2026-12-21", "15:00", "Standup", Kind.Event, endTime = "15:30", location = "Room 2", eventId = 1)
    private val call = AgendaItem("2026-12-21", "17:00", "Call mum", Kind.Todo)
    private val groups = listOf(
        AgendaGroup("Overdue", listOf(AgendaItem("2026-12-18", "", "Send the form", Kind.Todo))),
        AgendaGroup("Today", listOf(AgendaItem("2026-12-21", "", "Holiday", Kind.Event), standup, call)),
        AgendaGroup("Tomorrow", listOf(AgendaItem("2026-12-22", "09:00", "Lecture: renal physiology", Kind.Event, endTime = "10:00", location = "Hall B"))),
    )

    private val home = HomeUi(
        now = LocalDateTime.of(2026, 12, 21, 14, 32),
        mode = "Work",
        dots = List(24) { if (it in 7..14) (if (it == 12) Dot.Distracted else Dot.Used) else Dot.Quiet },
        next = listOf("Today" to standup, "Today" to call, "Overdue" to groups[0].items[0]),
        favorites = listOf("Phone", "Messages", "WhatsApp", "Gmail", "Outlook", "Camera").map(::app),
        waiting = 3,
        unread = 2,
    )

    @Test fun home() = shoot("home") { HomeContent(home, object : HomeActions {}) }

    @Test fun homeUnfinished() = shoot("home-unfinished") {
        HomeContent(HomeUi(now = home.now, favorites = home.favorites.take(3), needsSetup = true), object : HomeActions {})
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun homeSmallPhone() = shoot("home-small") { HomeContent(home, object : HomeActions {}) }

    @Test fun apps() = shoot("apps") {
        AppsContent(AppsUi(apps, calm = setOf("whatsapp", "youtube"), favorites = listOf("phone")), object : AppsActions {}, autoFocus = false)
    }

    @Test fun appsSearch() = shoot("apps-search") {
        AppsContent(AppsUi(apps, query = "cam"), object : AppsActions {}, autoFocus = false)
    }

    @Test fun inbox() = shoot("inbox") {
        val now = today.atTime(14, 32).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val items = listOf(
            InboxItem("a", "whatsapp", "Priya", SourceKind.Message, 2, now - 1_320_000, lines = listOf("are we still on for 6?", "the menu: https://example.com/menu"), signal = Signal.Question, links = listOf("https://example.com/menu")),
            InboxItem("b", "outlook", "Dr. Shah", SourceKind.Email, 1, now - 12_600_000),
            InboxItem("c", "dialer", "Mum", SourceKind.Call, 1, now - 17_520_000, number = "+1"),
            InboxItem("d", "gmail", "Library", SourceKind.Email, 3, now - 90_000_000, quiet = true),
        )
        InboxContent(
            InboxUi(
                threads = InboxLogic.organize(items, Sorting(), Group.All, now),
                expanded = "priya",
                appLabels = mapOf("whatsapp" to "WhatsApp", "outlook" to "Outlook", "gmail" to "Gmail"),
                now = now,
            ),
            object : InboxActions { override fun canReply(item: InboxItem) = item.key == "a" },
        )
    }

    @Test fun calendar() = shoot("calendar") { CalendarContent(CalendarUi(today, groups), object : CalendarActions {}) }

    @Test fun setup() = shoot("setup") { SetupContent(setOf(Step.Calendar, Step.Kula), onDone = {}) {} }

    @Test fun calmOff() = shoot("calm-off") { CalmOffContent("WhatsApp", switchedOn = false, {}, {}, {}, {}) }

    @Test fun calmApps() = shoot("calm-apps") { CalmAppsContent(apps, setOf("whatsapp"), onBack = {}) {} }

    @Test fun modes() = shoot("modes") { ModesScreen(onClose = {}) }
}
