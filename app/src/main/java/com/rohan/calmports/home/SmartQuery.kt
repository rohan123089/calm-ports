package com.rohan.calmports.home

/** Conservative detectors for direct URL and phone-number actions in search. */
object SmartQuery {
    private val URL_WITH_SCHEME = Regex("""^https?://\S+\.\S+$""", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN = Regex(
        """^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+(?:com|org|net|edu|gov|io|co|ai|app|dev|me|uk|ca|au|de|fr|info|xyz)(?:[/?#]\S*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val PHONE_CHARS = Regex("""^[+]?[0-9()\-.\s]+$""")
    private val ISO_DATE = Regex("""^\d{4}-\d{1,2}-\d{1,2}$""")
    private val YEAR_RANGE = Regex("""^(19|20)\d{2}\s*-\s*(19|20)\d{2}$""")

    /** Normalized http(s) URL if [raw] looks like a link or bare domain, else null. */
    fun openUrl(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || ' ' in s) return null
        return when {
            URL_WITH_SCHEME.matches(s) -> s
            BARE_DOMAIN.matches(s) -> "https://$s"
            else -> null
        }
    }

    /** Normalized dialable number if [raw] looks like a phone number (7–15 digits), else null. */
    fun phoneNumber(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || ISO_DATE.matches(s) || YEAR_RANGE.matches(s) || !PHONE_CHARS.matches(s)) return null
        val digits = s.count { it.isDigit() }
        if (digits !in 7..15) return null
        return s
    }
}
