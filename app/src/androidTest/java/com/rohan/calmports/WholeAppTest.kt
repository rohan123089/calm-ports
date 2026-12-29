package com.rohan.calmports

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Opens the real app and goes through every page, with a calendar full of awkward events. */
@RunWith(AndroidJUnit4::class)
class WholeAppTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now()
    private lateinit var app: ActivityScenario<MainActivity>

    private fun at(days: Long, hour: Int, minute: Int = 0) = today.plusDays(days).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun utc(days: Long) = today.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Before fun start() {
        val test = InstrumentationRegistry.getInstrumentation()
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.RECORD_AUDIO)
            .forEach { test.uiAutomation.grantRuntimePermission(ctx.packageName, it) }
        test.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        try { fill() } finally { test.uiAutomation.dropShellPermissionIdentity() }
        ctx.getSharedPreferences("calm_home", 0).edit().putBoolean("setup_done", true).commit()
        ctx.getSharedPreferences("calm_calendar", 0).edit().clear().commit()
        ctx.getSharedPreferences("calm_days", 0).edit().clear().commit()
        ctx.getSharedPreferences("calm_modes", 0).edit().clear().commit()
        java.io.File(ctx.filesDir, "days").deleteRecursively()
        ctx.getSharedPreferences("calm_plans", 0).edit().clear().commit()
        app = ActivityScenario.launch(MainActivity::class.java)
        see("Memo")
    }

    @After fun stop() = app.close()

    private fun fill() {
        val r = ctx.contentResolver
        r.delete(Calendars.CONTENT_URI, "${Calendars.ACCOUNT_TYPE} = 'LOCAL'", null)
        val asSync = Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, "Phone").appendQueryParameter(Calendars.ACCOUNT_TYPE, "LOCAL").build()
        val id = ContentUris.parseId(r.insert(asSync, ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, "Phone"); put(Calendars.ACCOUNT_TYPE, "LOCAL"); put(Calendars.NAME, "Mine"); put(Calendars.CALENDAR_DISPLAY_NAME, "Mine")
            put(Calendars.CALENDAR_COLOR, 0xFF9FE1E7.toInt()); put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, "Phone")
            put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
        })!!)
        fun event(title: String?, from: Long, to: Long?, more: ContentValues.() -> Unit = {}) {
            r.insert(Events.CONTENT_URI, ContentValues().apply {
                put(Events.CALENDAR_ID, id); put(Events.TITLE, title); put(Events.DTSTART, from); if (to != null) put(Events.DTEND, to)
                put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id); more()
            })
        }
        event("Lecture", at(0, 10), at(0, 11)) {
            put(Events.EVENT_LOCATION, "Hall B"); put(Events.DESCRIPTION, "<p>Notes &amp; slides</p><a href=\"https://school.instructure.com/a?b=1&amp;c=2\">Canvas</a> {odd} [brackets] \\ $1")
        }
        val soon = System.currentTimeMillis() - 60_000
        event("Plan tomorrow", soon, soon + 15 * 60_000)
        event("Overlap one", at(0, 10, 15), at(0, 12))
        event("Overlap two", at(0, 10, 30), at(0, 13)) { put(Events.EVENT_LOCATION, "https://us02web.zoom.us/j/1") }
        event("Past midnight", at(0, 23), at(1, 2))
        event("No length", at(0, 14), at(0, 14))
        event("", at(0, 15), at(0, 15, 5))
        event("🎉 שלום a very long title that goes on and on ".repeat(6), at(1, 9), at(1, 10))
        event("Two days long", at(-1, 9), at(1, 18))
        event("Every day", at(-20, 8), null) { put(Events.DURATION, "PT45M"); put(Events.RRULE, "FREQ=DAILY;COUNT=60") }
        event("Whole day", utc(0), utc(1)) { put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC") }
        repeat(7) { n -> event("Long stay $n", utc(-n.toLong()), utc(30L + n)) { put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC") } }
        repeat(30) { n -> event("Later $n", at(3L + n, 7 + n % 12), at(3L + n, 9 + n % 12)) { put(Events.EVENT_COLOR, 0xFFDC2127.toInt() + n * 997) } }
    }

    private fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    private fun see(words: String, part: Boolean = false) = see(hasText(words, substring = part), words)
    private fun see(m: SemanticsMatcher, words: String) = wait("\"$words\" to show") { has(m) }
    private fun wait(what: String, until: () -> Boolean) = try {
        compose.waitUntil(what, 20_000, until)
    } catch (e: ComposeTimeoutException) {
        val shown = compose.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes(atLeastOneRootRequired = false).flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        throw AssertionError("Waited for $what. Saved: ${ctx.getSharedPreferences("calm_calendar", 0).all}. On screen: ${shown.joinToString(" | ").take(900)}", e)
    }
    /** Scrolls the calendar list to a line. */
    private fun scrollTo(words: String) {
        see(hasScrollToNodeAction(), "a list")
        wait("\"$words\" in the list") {
            compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().indices.any { i ->
                runCatching { compose.onAllNodes(hasScrollToNodeAction())[i].performScrollToNode(hasText(words)) }.isSuccess
            }
        }
    }
    private fun tap(words: String, part: Boolean = false) { see(words, part); compose.onAllNodes(hasText(words, substring = part)).onFirst().performClick(); compose.waitForIdle() }
    private fun back() { app.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private val grid = hasContentDescription("Calendar, ", substring = true)
    private fun calendar() { compose.onRoot().performTouchInput { swipeLeft() }; see("3 days") }

    @Test fun homeMemoAndInbox() {
        tap("Memo")
        see("Discard")
        compose.onNode(hasSetTextAction()).performTextInput("Ask Claude to plan the page. Remind me to buy milk tomorrow at 5pm. Book a table {odd} [x]")
        tap("Next")
        compose.waitForIdle()
        back()
        compose.waitForIdle()
        app.recreate()
        see("Memo")
        compose.onRoot().performTouchInput { swipeRight() }
        see("Messages")
        compose.onRoot().performTouchInput { swipeLeft() }
        see("Memo")
    }

    @Test fun everyEventOpens() {
        calendar()
        listOf("Lecture", "Overlap one", "Overlap two", "Past midnight", "No length", "(no title)", "Every day", "Whole day", "Two days long").forEach {
            scrollTo(it)
            tap(it)
            see("FROM")
            back()
            see("3 days")
        }
    }

    @Test fun calendarViewsTakeAnyTouch() {
        calendar()
        for (view in listOf("Week", "3 days", "Day", "Week")) {
            tap(view)
            see(grid, view)
            wait("events in $view") { has(grid and !hasContentDescription(" 0 items", substring = true)) }
            val g = compose.onNode(grid)
            repeat(3) { g.performTouchInput { swipe(Offset(width * .85f, height * .6f), Offset(width * .25f, height * .6f), 120) } }
            repeat(4) { g.performTouchInput { swipe(Offset(width * .25f, height * .6f), Offset(width * .85f, height * .6f), 120) } }
            g.performTouchInput { swipe(Offset(centerX, height * .8f), Offset(centerX, height * .3f), 90) }
            g.performTouchInput { swipe(Offset(centerX, height * .4f), Offset(centerX, height * .95f), 90) }
            g.performTouchInput { pinch(Offset(centerX, centerY - 50), Offset(centerX, centerY - 400), Offset(centerX, centerY + 50), Offset(centerX, centerY + 400), 200) }
            g.performTouchInput { pinch(Offset(centerX, centerY - 400), Offset(centerX, centerY - 10), Offset(centerX, centerY + 400), Offset(centerX, centerY + 10), 200) }
            g.performTouchInput { pinch(Offset(centerX - 60, centerY), Offset(centerX - 400, centerY), Offset(centerX + 60, centerY), Offset(centerX + 400, centerY), 200) }
            g.performTouchInput { pinch(Offset(centerX - 400, centerY), Offset(centerX - 20, centerY), Offset(centerX + 400, centerY), Offset(centerX + 20, centerY), 200) }
            g.performTouchInput { click(Offset(width * .9f, height * .9f)); advanceEventTime(60); click(Offset(width * .9f, height * .9f)) }
            compose.waitForIdle()
            if (has(hasText("Back"))) back()   // the tap opened an event
            tap("Today")
        }
        tap("List")
        scrollTo("Lecture")
    }

    @Test fun calendarRemembersItsView() {
        calendar()
        tap("Week")
        see(grid, "the week")
        wait("events in the week") { has(grid and !hasContentDescription(" 0 items", substring = true)) }
        wait("the view to be saved") { ctx.getSharedPreferences("calm_calendar", 0).getInt("mode", 0) == 7 }
        compose.onRoot().performTouchInput { swipe(Offset(width * .3f, 260f), Offset(width * .95f, 260f), 150) }
        see("Memo")
        calendar()
        see(grid, "the week again")
        app.recreate()
        see("Memo")
        calendar()
        see(grid, "the week after restarting")
    }

    /** Swipes up for Apps, then goes through Settings, as there is no button for it on the calendar. */
    private fun calendarSettings(then: () -> Unit) {
        compose.onRoot().performTouchInput { swipeUp() }
        tap("Settings")
        see("Swipes and search")
        tap("Calendar")
        see("Mine")
        then()
        repeat(3) { back() }
        see("Memo")
    }

    @Test fun homeHasNoInboxOrAppsButton() {
        assertFalse(has(hasText("Apps")) || has(hasText("Messages")))
        tap("Inbox")
        see("Choose a folder for your Inbox")
        back()
        see("Memo")
        compose.onRoot().performTouchInput { swipeUp() }
        see(hasSetTextAction(), "Search after swiping up from the bottom edge")
        back()
        see("Memo")
        compose.onAllNodes(hasText("Camera")).onFirst().performTouchInput { swipe(center, Offset(centerX, centerY - 500f), 200) }
        see(hasSetTextAction(), "Search after swiping up from a tile")
        back()
        see("Memo")
        compose.onRoot().performTouchInput { swipeRight() }
        see("Messages")
        back()
        see("Memo")
        calendar()
        assertFalse(has(hasText("Calendar settings", substring = true)))
    }

    @Test fun calendarSettingsHideAndShow() {
        calendar()
        see("Long stay 0")
        back()
        calendarSettings { tap("Mine") }
        calendar()
        wait("the calendar to be hidden") { !has(hasText("Long stay 0")) }
        back()
        calendarSettings { tap("Mine"); tap("Peacock") }
        calendar()
        wait("the color to be hidden") { !has(hasText("Long stay 0")) }
        back()
        calendarSettings { tap("Peacock") }
        calendar()
        scrollTo("Lecture")
    }

    @Test fun searchFindsAndOpens() {
        compose.onRoot().performTouchInput { swipeUp() }
        val box = hasSetTextAction()
        see(box, "the search box")
        for (words in listOf("lec", "{", "[", "todo call mum tomorrow at 5pm", "(2+3)*4", "\\", "note *")) {
            compose.onNode(box).performTextInput(words)
            compose.waitForIdle()
            tap("Clear")
        }
        compose.onNode(box).performTextInput("Lecture")
        see("Hall B", part = true)
    }

    @Test fun aSwipeFinishesWhatIsInTheCalendar() {
        compose.onRoot().performTouchInput { swipeUp() }
        val box = hasSetTextAction()
        see(box, "the search box")
        // "Overlap one" and "Overlap two" are both events; "note" keeps names and Google out of it.
        compose.onNode(box).performTextInput("note Past ")
        see(hasContentDescription("Complete: note Past midnight"), "the grey rest of a calendar event")
        compose.onNode(box).performTouchInput { swipe(Offset(width * 0.3f, centerY), Offset(width * 0.95f, centerY), 300) }
        wait("the swipe to fill it in") { has(hasSetTextAction() and hasText("note Past midnight")) }
    }

    @Test fun scrollingTheDrawerHidesTheKeyboard() {
        fun keyboard(): Boolean {
            var up = false
            app.onActivity { up = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true }
            return up
        }
        compose.onRoot().performTouchInput { swipeUp() }
        see(hasSetTextAction(), "the search box")
        wait("the keyboard to come up") { keyboard() }
        // Home looks for a stray keyboard just after it opens, and must leave this one alone.
        Thread.sleep(1_000)
        assertTrue("The keyboard went away by itself", keyboard())
        compose.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.45f), Offset(centerX, height * 0.3f), 300) }
        wait("the keyboard to go") { !keyboard() }
        see(hasSetTextAction(), "the search box after scrolling")
    }

    @Test fun anAppHiddenByAModeIsNotFoundBySearch() {
        val chrome = hasText("Chrome")
        fun search() {
            compose.onRoot().performTouchInput { swipeUp() }
            see(hasSetTextAction(), "the search box")
            compose.onNode(hasSetTextAction()).performTextInput("Chrom")
        }
        search()
        see(chrome, "Chrome with no mode on")
        back()
        see("Memo")
        com.rohan.calmports.modes.ModeStore(ctx).run {
            saveModes(listOf(com.rohan.calmports.modes.Mode(1, "Study", hidePackages = setOf("com.android.chrome"))))
            setPick(com.rohan.calmports.modes.Pick(1, null))
        }
        search()
        Thread.sleep(1_500)
        compose.waitForIdle()
        assertFalse("Search found an app the mode hides", has(chrome))
    }

    @Test fun pinnedAppsAreOnHome() {
        see("Memo")
        val pins = ctx.getSharedPreferences("calm_home", 0).getString("favorites", "").orEmpty().split('\n').filter { it.isNotEmpty() }
        assertFalse("Nothing is pinned to begin with", pins.isEmpty())
        val name = ctx.packageManager.getLaunchIntentForPackage(pins.first())!!.resolveActivityInfo(ctx.packageManager, 0).loadLabel(ctx.packageManager).toString()
        val icon = hasContentDescription(name) and hasClickAction()
        see(icon, "$name under the tiles")
        compose.onNode(icon).performTouchInput { longClick() }
        see("Back")
        back()
        see("Memo")
    }

    @Test fun pullingUnderThePinnedAppsOpensTheShelf() {
        compose.onRoot().performTouchInput { swipeUp() }
        see(hasSetTextAction(), "the search box")
        val line = hasContentDescription("Hidden and archived apps")
        val inside = hasText("wait here", substring = true)
        see(line, "the line to pull")
        assertFalse(has(inside))
        compose.onNode(line).performTouchInput { swipe(center, Offset(centerX, centerY + 500f), 300) }
        see(inside, "the shelf after pulling down")
        compose.onNode(line).performTouchInput { swipe(center, Offset(centerX, centerY - 500f), 300) }
        wait("the shelf to close") { !has(inside) }
    }

    @Test fun swipingDownLeavesTheDrawer() {
        for (from in listOf("the list", "the search box")) {
            compose.onRoot().performTouchInput { swipeUp() }
            see(hasSetTextAction(), "the search box")
            // The keyboard covers the bottom, so both swipes stay in the top half.
            val y = if (from == "the list") 0.4f else 0.08f
            compose.onRoot().performTouchInput { swipe(Offset(centerX, height * y), Offset(centerX, height * (y + 0.35f)), 250) }
            see("Memo")
            wait("the drawer to go after swiping down on $from") { !has(hasSetTextAction()) }
        }
        // Back works the same with Home waiting behind.
        compose.onRoot().performTouchInput { swipeUp() }
        see(hasSetTextAction(), "the search box")
        assertFalse("Home can be reached behind the drawer", has(hasText("Memo")))
        back()
        see("Memo")
        // A small pull springs back.
        compose.onRoot().performTouchInput { swipeUp() }
        see(hasSetTextAction(), "the search box")
        compose.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.4f), Offset(centerX, height * 0.43f), 600) }
        compose.waitForIdle()
        see(hasSetTextAction(), "the search box after a small pull")
    }

    @Test fun daysStartSaveAndDelete() {
        fun openDays() {
            app.close()
            app = ActivityScenario.launch(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true))
            tap("Your days")
        }
        openDays()
        see("No days saved.")
        tap("Save my days")
        wait("saving to start") { ctx.getSharedPreferences("calm_days", 0).getBoolean("on", false) }
        val file = java.io.File(ctx.filesDir, "days/$today.txt")
        wait("today to be saved") { file.exists() && file.readText().contains("Lecture") }
        repeat(2) { back() }
        see("Memo")
        openDays()
        see("Share")
        tap("Save my days")
        wait("saving to stop") { !ctx.getSharedPreferences("calm_days", 0).getBoolean("on", true) }
        scrollTo("Delete everything")
        tap("Delete everything")
        tap("Tap again to delete every day")
        see("No days saved.")
        assertFalse(file.exists())
    }

    /** Makes the template by hand, opens it from its event on Home, fills it in, then works through a day. */
    @Test fun planTomorrowFromHome() {
        app.close()
        app = ActivityScenario.launch(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true))
        scrollTo("Templates")
        tap("Templates")
        tap("New template")
        see("When saved".uppercase())
        listOf("Plan tomorrow", "First", "Then", "Later").forEachIndexed { i, words -> compose.onAllNodes(hasSetTextAction())[i].performTextInput(words) }
        tap("Save")
        see("First, Then, Later")
        repeat(2) { back() }
        see("Memo")
        tap("Plan tomorrow")
        see("Save")
        compose.onNode(hasContentDescription("First")).performTextInput("Approach to Edema")
        compose.onNode(hasContentDescription("Then")).performTextInput("Ten questions")
        // The buttons ride up with the keyboard. One tap has to be enough once it has stopped moving.
        val typed = System.currentTimeMillis()
        wait("the keyboard to settle") { System.currentTimeMillis() - typed > 2_000 }
        tap("Save")
        val plans = ctx.getSharedPreferences("calm_plans", 0)
        wait("the plan to be saved") { plans.all.any { it.key.startsWith("day:") && "${it.value}".contains("Approach to Edema") } }
        wait("its event to leave Home") { !has(hasText("Plan tomorrow")) }
        // The same plan, as if it were the next morning. Before 4:00 Home stays quiet, so there is nothing to see then.
        if (java.time.LocalTime.now().hour !in 4..22) return
        val saved = plans.all.entries.first { it.key.startsWith("day:") }
        app.close()
        plans.edit().remove(saved.key).putString("day:$today", "${saved.value}").commit()
        app = ActivityScenario.launch(MainActivity::class.java)
        see("First: Approach to Edema")
        tap("Done")
        see("Then: Ten questions")
        tap("Undo")
        see("First: Approach to Edema")
        tap("Skip")
        see("Then: Ten questions")
        tap("Done")
        wait("the day to be done") { !has(hasText("Then: Ten questions")) }
    }

    @Test fun everySettingsPageOpens() {
        app.close()
        app = ActivityScenario.launch(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true))
        for (page in listOf("Setup", "Modes", "Apps", "Calendar", "Templates", "Your days", "Connections", "Swipes and search")) {
            see("Swipes and search")
            scrollTo(page)
            tap(page)
            compose.waitForIdle()
            back()
        }
        see("Swipes and search")
    }

    @Test fun modeTurnsOnForAWhileAndStaysOnHome() {
        val saved = ctx.getSharedPreferences("calm_modes", 0)
        tap("No mode")
        see("WHAT EACH ONE DOES")
        tap("Study")
        wait("an end time to be saved") { saved.getInt("override", 0) == 1 && saved.getLong("override_until", 0) > System.currentTimeMillis() }
        tap("Until I stop")
        wait("no end time") { !saved.contains("override_until") }
        tap("30 min")
        wait("an end time again") { saved.contains("override_until") }
        back()
        see("Study")
        // Its time runs out while you are elsewhere.
        saved.edit().putLong("override_until", 1).commit()
        app.recreate()
        see("No mode")
    }

    @Test fun aModeIsMadeAndDeleted() {
        val saved = ctx.getSharedPreferences("calm_modes", 0)
        fun modes() = saved.getString("modes", "").orEmpty()
        tap("No mode")
        // Backing out of a new mode leaves nothing behind.
        tap("New mode")
        see("What apps do")
        back()
        see("WHAT EACH ONE DOES")
        assertFalse(modes().contains("New mode"))
        tap("New mode")
        tap("When")
        tap("Add a time")
        wait("the time to be saved") { modes().contains("New mode") && saved.getString("schedule", "").orEmpty().contains("\"mode\":3") }
        back()
        tap("Gray screen")
        wait("gray to be saved") { modes().split("\"gray\":true").size == 3 }   // Wind-down is gray already
        tap("What apps do")
        see("Every app opens as normal.")
        back()
        tap("Delete this mode")
        tap("Tap again to delete", part = true)
        see("WHAT EACH ONE DOES")
        wait("it to be gone") { !modes().contains("New mode") && !saved.getString("schedule", "").orEmpty().contains("\"mode\":3") }
    }

    @Test fun aScheduledModeCanKeepGoing() {
        val saved = ctx.getSharedPreferences("calm_modes", 0)
        // Study all day, every day, so it is on whenever this runs.
        saved.edit().putString("modes", "[{\"id\":1,\"name\":\"Study\"}]").putString("schedule", "[{\"start\":1,\"end\":0,\"mode\":1}]").commit()
        app.recreate()
        tap("Study")
        tap("30 min more")
        wait("a later end") { saved.getInt("override", 0) == 1 && saved.getLong("override_until", 0) > System.currentTimeMillis() }
        tap("No mode")
        wait("no mode, with an end") { saved.getInt("override", 9) == 0 && saved.contains("override_until") }
        assertFalse(has(hasText("Until I stop")))
    }
}
