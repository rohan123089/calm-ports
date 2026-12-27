package com.rohan.calmports.calendar

/**
 * The provider still reports Google's old palette, while Google Calendar draws the new one.
 * This turns one into the other, so an event has the color you see there. Any other color is left as it is.
 */
object CalendarColors {
    /** Stands for Kula to-dos, which have no color of their own. */
    const val TODO = 0
    private const val PLAIN = 0x9AA0A6

    private val names = mapOf(
        0x795548 to "Cocoa", 0xE67C73 to "Flamingo", 0xD50000 to "Tomato", 0xF4511E to "Tangerine", 0xEF6C00 to "Pumpkin",
        0xF09300 to "Mango", 0x009688 to "Eucalyptus", 0x0B8043 to "Basil", 0x7CB342 to "Pistachio", 0xC0CA33 to "Avocado",
        0xE4C441 to "Citron", 0xF6BF26 to "Banana", 0x33B679 to "Sage", 0x039BE5 to "Peacock", 0x4285F4 to "Cobalt",
        0x3F51B5 to "Blueberry", 0x7986CB to "Lavender", 0xB39DDB to "Wisteria", 0x616161 to "Graphite", 0xA79B8E to "Birch",
        0xAD1457 to "Radicchio", 0xD81B60 to "Cherry blossom", 0x8E24AA to "Grape", 0x9E69AF to "Amethyst",
    )

    private val modern = mapOf(
        // Event colors
        0xA4BDFC to 0x7986CB, 0x7AE7BF to 0x33B679, 0xDBADFF to 0x8E24AA, 0xFF887C to 0xE67C73, 0xFBD75B to 0xF6BF26,
        0xFFB878 to 0xF4511E, 0x46D6DB to 0x039BE5, 0xE1E1E1 to 0x616161, 0x5484ED to 0x3F51B5, 0x51B749 to 0x0B8043,
        0xDC2127 to 0xD50000,
        // Calendar colors
        0xAC725E to 0x795548, 0xD06B64 to 0xE67C73, 0xF83A22 to 0xD50000, 0xFA573C to 0xF4511E, 0xFF7537 to 0xEF6C00,
        0xFFAD46 to 0xF09300, 0x42D692 to 0x009688, 0x16A765 to 0x0B8043, 0x7BD148 to 0x7CB342, 0xB3DC6C to 0xC0CA33,
        0xFBE983 to 0xE4C441, 0xFAD165 to 0xF6BF26, 0x92E1C0 to 0x33B679, 0x9FE1E7 to 0x039BE5, 0x9FC6E7 to 0x4285F4,
        0x4986E7 to 0x3F51B5, 0x9A9CFF to 0x7986CB, 0xB99AFF to 0xB39DDB, 0xC2C2C2 to 0x616161, 0xCABDBF to 0xA79B8E,
        0xCCA6AC to 0xAD1457, 0xF691B2 to 0xD81B60, 0xCD74E6 to 0x8E24AA, 0xA47AE2 to 0x9E69AF,
    )

    /** An opaque color for an event. [reported] is what the provider gave, 0 if it gave none. */
    fun of(reported: Int): Int {
        val rgb = if (reported == 0) PLAIN else reported and 0xFFFFFF
        return (modern[rgb] ?: rgb) or (0xFF shl 24)
    }

    fun name(color: Int): String = if (color == TODO) "Kula to-dos" else names[color and 0xFFFFFF] ?: "Other color"
}
