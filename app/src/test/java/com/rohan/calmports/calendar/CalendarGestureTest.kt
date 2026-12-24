package com.rohan.calmports.calendar

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.CalEvent
import com.rohan.calmports.ui.CalmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/** Uses fingers on the day and week views, inside the same swipeable pages as in the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class CalendarGestureTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 12, 24)
    private val grid = CalendarGridState(7)
    private val pages = PagerState(currentPage = 1) { 2 }
    private var opened: AgendaItem? = null
    private var made: Pair<Long, Long>? = null
    private fun ms(day: Int, hour: Int) = today.withDayOfMonth(day).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun start() {
        val events = listOf(CalEvent("Jazz", ms(24, 13), ms(24, 15), false, "c", color = CalendarColors.of(0xFF5484ED.toInt())))
        compose.setContent {
            CalmTheme {
                HorizontalPager(pages) { page ->
                    if (page == 1) CalendarContent(
                        CalendarUi(today, now = today.atTime(12, 0), events = events),
                        object : CalendarActions {
                            override fun open(event: AgendaItem) { opened = event }
                            override fun newEvent(startMs: Long, endMs: Long) { made = startMs to endMs }
                        },
                        grid,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onNode(hasContentDescription("Calendar, ", substring = true)).performTouchInput(block)
        compose.waitForIdle()
    }
    private fun at(day: Int, hour: Float) = Offset(
        (grid.vwLeft() + (today.withDayOfMonth(day).toEpochDay() - grid.base - grid.x + .5f) * grid.w),
        grid.headTop() + hour * grid.h - grid.y,
    )
    private fun CalendarGridState.headTop() = compose.onNode(hasContentDescription("Calendar, ", substring = true)).fetchSemanticsNode().size.height - vh
    private fun CalendarGridState.vwLeft() = compose.onNode(hasContentDescription("Calendar, ", substring = true)).fetchSemanticsNode().size.width - vw

    @Test fun swipingChangesTheWeekAndNotThePage() {
        start()
        val first = LocalDate.of(2026, 12, 20).toEpochDay()
        assertEquals(first, grid.firstDay)
        touch { swipe(Offset(width * .8f, height * .5f), Offset(width * .3f, height * .5f), 150) }
        assertEquals(first + 7, grid.firstDay)
        touch { swipe(Offset(width * .3f, height * .5f), Offset(width * .8f, height * .5f), 150) }
        touch { swipe(Offset(width * .3f, height * .5f), Offset(width * .8f, height * .5f), 150) }
        assertEquals(first - 7, grid.firstDay)
        assertEquals(1, pages.currentPage)
    }

    @Test fun pinchingUpAndDownZoomsOnlyTheHours() {
        start()
        val h = grid.h
        touch { pinch(Offset(centerX, centerY - 60), Offset(centerX, centerY - 260), Offset(centerX, centerY + 60), Offset(centerX, centerY + 260), 300) }
        assertTrue("${grid.h} from $h", grid.h > h * 1.5f)
        assertEquals(7, grid.mode)
        assertEquals(grid.x, Math.round(grid.x).toFloat(), 0f)
    }

    @Test fun pinchingSidewaysGoesToFewerDaysAndBack() {
        start()
        touch { pinch(Offset(centerX - 100, centerY), Offset(centerX - 300, centerY), Offset(centerX + 100, centerY), Offset(centerX + 300, centerY), 300) }
        assertTrue("${grid.mode}", grid.mode in 1..4)
        assertEquals(grid.vw / grid.mode, grid.w, 1f)
        touch { pinch(Offset(centerX - 450, centerY), Offset(centerX - 40, centerY), Offset(centerX + 450, centerY), Offset(centerX + 40, centerY), 300) }
        assertEquals(7, grid.mode)
    }

    @Test fun tappingAnEventOpensIt() {
        start()
        val p = at(24, 14f)
        touch { click(p) }
        assertEquals("Jazz", opened?.title)
    }

    @Test fun tappingADateOpensThatDay() {
        start()
        val p = Offset(at(22, 0f).x, 40f)
        touch { click(p) }
        assertEquals(1, grid.mode)
        assertEquals(today.withDayOfMonth(22).toEpochDay(), grid.firstDay)
        compose.onNodeWithText("Tue 22 Dec").assertIsDisplayed()
    }

    @Test fun tappingAnEmptyHourTwiceSlowlyMakesAnEventThere() {
        start()
        val p = at(23, 14.2f)
        touch { click(p) }
        touch { advanceEventTime(600); click(p) }
        assertEquals(ms(23, 14) to ms(23, 15), made)
    }

    @Test fun doubleTapZooms() {
        start()
        val h = grid.h
        val p = at(23, 14.2f)
        touch { click(p); advanceEventTime(80); click(p) }
        assertTrue(grid.h > h * 1.5f)
        assertEquals(null, made)
    }

    @Test fun scrollingStopsAtMidnight() {
        start()
        repeat(4) { touch { swipe(Offset(centerX, height * .8f), Offset(centerX, height * .2f), 100) } }
        assertEquals(grid.maxY(), grid.y, 1f)
        assertEquals(1, pages.currentPage)
    }

    @Test fun viewsSwitchAndTodayComesBack() {
        start()
        compose.onNodeWithText("3 days").performClick()
        compose.waitForIdle()
        assertEquals(today.toEpochDay(), grid.firstDay)
        touch { swipe(Offset(width * .8f, height * .5f), Offset(width * .4f, height * .5f), 100) }
        assertTrue(grid.firstDay > today.toEpochDay())
        compose.onNodeWithText("Today").performClick()
        compose.waitForIdle()
        assertEquals(today.toEpochDay(), grid.firstDay)
        compose.onNodeWithText("List").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nothing in the next two weeks.").assertIsDisplayed()
    }
}
