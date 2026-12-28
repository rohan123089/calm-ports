package com.rohan.calmports.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupSummaryTest {
    @Test fun allOn() = assertEquals(SetupSummary("Permissions and home screen", "On"), setupSummary(ESSENTIAL, emptySet()))

    @Test fun namesWhatIsOff() =
        assertEquals(SetupSummary("Still off: Accessibility, Kula folder", "Check"), setupSummary(setOf(Step.Notifications, Step.Calendar), emptySet()))

    @Test fun brokenComesFirst() =
        assertEquals(SetupSummary("Not working: Weather", "Check"), setupSummary(emptySet(), setOf(Step.Weather)))
}
