package com.rohan.calmports.service

/** What a System UI window means for the calm screen, which is drawn above it. */
enum class Floating {
    /** A status bar, navigation bar or anything else to draw over as usual. */
    None,

    /** A collapsed bubble against the left or right edge: leave that strip uncovered. */
    BubbleLeft,
    BubbleRight,

    /** An open bubble or the notification shade: get out of the way until it closes. */
    Open;

    companion object {
        /**
         * Judged by shape alone, as Android does not say which window is a bubble. The bounds are
         * those of the part that takes touches, in pixels.
         */
        fun of(left: Int, top: Int, right: Int, bottom: Int, screenWidth: Int, screenHeight: Int): Floating {
            val width = right - left
            val height = bottom - top
            if (screenWidth <= 0 || screenHeight <= 0 || width <= 0 || height <= 0) return None
            if (width >= screenWidth * 0.9 && height >= screenHeight * 0.6) return Open
            // Roughly square, though one hanging off the edge is reported narrower than it is tall.
            val bubble = width >= screenWidth * 0.08 && width <= screenWidth * 0.25 &&
                height >= width * 0.8 && height <= screenWidth * 0.25 &&
                top > screenHeight * 0.03 && bottom < screenHeight * 0.97
            return when {
                !bubble -> None
                left <= screenWidth * 0.05 -> BubbleLeft
                right >= screenWidth * 0.95 -> BubbleRight
                else -> None
            }
        }
    }
}
