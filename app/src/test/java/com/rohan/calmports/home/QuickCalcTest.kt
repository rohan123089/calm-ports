package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickCalcTest {
    @Test fun evaluatesArithmeticPrecedenceAndParentheses() {
        assertEquals("42", QuickCalc.evaluate("12 + 30"))
        assertEquals("14", QuickCalc.evaluate("2 + 3 * 4"))
        assertEquals("20", QuickCalc.evaluate("(2 + 3) × 4"))
        assertEquals("2.5", QuickCalc.evaluate("5 ÷ 2"))
        assertEquals("12.6", QuickCalc.evaluate("15% of 84"))
        assertEquals("4", QuickCalc.evaluate("-6 + 10"))
    }

    @Test fun ignoresPlainNumbersDatesPhoneNumbersAndInvalidInput() {
        assertNull(QuickCalc.evaluate(""))
        assertNull(QuickCalc.evaluate("42"))
        assertNull(QuickCalc.evaluate("2026-12-23"))
        assertNull(QuickCalc.evaluate("2026-12"))
        assertNull(QuickCalc.evaluate("2020-2025"))
        assertNull(QuickCalc.evaluate("555-123-4567"))
        assertNull(QuickCalc.evaluate("+1-415-555-0100"))
        assertNull(QuickCalc.evaluate("555-0199"))
        assertNull(QuickCalc.evaluate("10 / 0"))
        assertNull(QuickCalc.evaluate("hello + world"))
        assertNull(QuickCalc.evaluate("(2 + 3"))
        assertNull(QuickCalc.evaluate("(".repeat(30) + "1" + ")".repeat(30)))
        assertNull(QuickCalc.evaluate("1+".repeat(50) + "1"))
    }
}
