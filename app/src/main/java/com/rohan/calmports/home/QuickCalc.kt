package com.rohan.calmports.home

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Tiny, safe offline calculator for the search bar (e.g. `12 * 34`, `(5+3)/2`, `15% of 84`).
 * Avoids triggering on plain numbers, dates (`2026-12-23`), or phone numbers.
 */
object QuickCalc {
    private const val MAX_LENGTH = 80
    private const val MAX_DEPTH = 16
    private val PERCENT_OF = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*%\s+of\s+(-?\d+(?:\.\d+)?)\s*$""", RegexOption.IGNORE_CASE)
    private val ISO_DATE = Regex("""^\d{4}-\d{1,2}-\d{1,2}$""")
    private val YEAR_MONTH = Regex("""^(19|20)\d{2}-(0?[1-9]|1[0-2])$""")
    private val YEAR_RANGE = Regex("""^(19|20)\d{2}\s*-\s*(19|20)\d{2}$""")
    private val ALLOWED_CHARS = Regex("""^[0-9+\-*/×÷().%\s]+$""")
    private val HAS_BINARY_OP = Regex("""\d\s*[+\-*/×÷]\s*[(0-9.-]""")

    fun evaluate(raw: String): String? {
        val input = raw.trim()
        if (input.isEmpty() || input.length > MAX_LENGTH) return null
        if (ISO_DATE.matches(input) || YEAR_MONTH.matches(input) || YEAR_RANGE.matches(input)) return null
        if (SmartQuery.phoneNumber(input) != null) return null

        PERCENT_OF.matchEntire(input)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val value = pct / 100.0 * base
            if (value.isNaN() || value.isInfinite()) return null
            return format(value)
        }

        if (!ALLOWED_CHARS.matches(input)) return null
        if (!HAS_BINARY_OP.containsMatchIn(input)) return null

        val normalized = input.replace('×', '*').replace('÷', '/').replace(Regex("\\s+"), "")
        val parser = Parser(normalized)
        val value = parser.parseExpression() ?: return null
        if (!parser.isAtEnd()) return null
        if (value.isNaN() || value.isInfinite()) return null
        return format(value)
    }

    private fun format(value: Double): String {
        val bd = BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain.lowercase(Locale.ROOT)
    }

    private class Parser(private val s: String) {
        private var pos = 0
        private var depth = 0

        fun isAtEnd(): Boolean = pos >= s.length

        fun parseExpression(): Double? {
            var left = parseTerm() ?: return null
            while (!isAtEnd()) {
                val op = s[pos]
                if (op != '+' && op != '-') break
                pos++
                val right = parseTerm() ?: return null
                left = if (op == '+') left + right else left - right
            }
            return left
        }

        private fun parseTerm(): Double? {
            var left = parseFactor() ?: return null
            while (!isAtEnd()) {
                val op = s[pos]
                if (op != '*' && op != '/') break
                pos++
                val right = parseFactor() ?: return null
                if (op == '/' && right == 0.0) return null
                left = if (op == '*') left * right else left / right
            }
            return left
        }

        private fun parseFactor(): Double? {
            if (isAtEnd() || depth > MAX_DEPTH) return null
            val ch = s[pos]
            if (ch == '+') {
                pos++
                return parseFactor()
            }
            if (ch == '-') {
                pos++
                return parseFactor()?.let { -it }
            }
            var value = if (ch == '(') {
                pos++
                depth++
                val inner = parseExpression()
                depth--
                if (inner == null || isAtEnd() || s[pos] != ')') return null
                pos++
                inner
            } else {
                parseNumber() ?: return null
            }
            if (!isAtEnd() && s[pos] == '%') {
                pos++
                value /= 100.0
            }
            return value
        }

        private fun parseNumber(): Double? {
            val start = pos
            var seenDot = false
            while (!isAtEnd()) {
                val c = s[pos]
                when {
                    c.isDigit() -> pos++
                    c == '.' && !seenDot -> {
                        seenDot = true
                        pos++
                    }
                    else -> break
                }
            }
            if (pos == start) return null
            return s.substring(start, pos).toDoubleOrNull()
        }
    }
}
