package io.github.lin8x.fluidtv.data

/**
 * The browser's link mode: which link, button or text box the arrows move to. Pure, so it's tested
 * (BrowserNavTest); the page's elements and their boxes come from JavaScript in the WebView.
 */
object BrowserNav {
    /** An element's box, in the page's viewport coordinates. */
    data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
        val cx get() = x + w / 2
        val cy get() = y + h / 2
    }

    enum class Dir { UP, DOWN, LEFT, RIGHT }

    /** How much a sideways offset counts against a candidate, compared with distance along the arrow. */
    const val ACROSS = 2.5f

    /**
     * The index of the element to move to from [from] in direction [dir], or -1 when there's nothing
     * further that way (then the page scrolls). Only elements whose centre lies beyond the current
     * one's centre (by a few pixels) in that direction count; the nearest along the arrow wins, with
     * sideways distance weighted [ACROSS] times, so Down prefers what's below over what's far aside.
     */
    fun pick(from: Box, boxes: List<Box>, dir: Dir, self: Int = -1): Int {
        var best = -1; var bestD = Float.MAX_VALUE
        boxes.forEachIndexed { i, b ->
            if (i == self) return@forEachIndexed
            val dx = b.cx - from.cx; val dy = b.cy - from.cy
            val ahead = when (dir) { Dir.RIGHT -> dx > 8; Dir.LEFT -> dx < -8; Dir.DOWN -> dy > 8; Dir.UP -> dy < -8 }
            if (!ahead) return@forEachIndexed
            val along = if (dir == Dir.LEFT || dir == Dir.RIGHT) kotlin.math.abs(dx) else kotlin.math.abs(dy)
            val across = if (dir == Dir.LEFT || dir == Dir.RIGHT) kotlin.math.abs(dy) else kotlin.math.abs(dx)
            val d = along + across * ACROSS
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /**
     * Switching from the pointer to links: the element nearest the point ([x], [y]), measured to the
     * edge of each box (0 when the point is inside it). Only elements on screen ([viewH] tall) count.
     */
    fun nearest(x: Float, y: Float, boxes: List<Box>, viewH: Float = Float.MAX_VALUE): Int {
        var best = -1; var bestD = Float.MAX_VALUE
        boxes.forEachIndexed { i, b ->
            if (b.y + b.h < 0 || b.y > viewH) return@forEachIndexed
            val dx = maxOf(b.x - x, 0f, x - b.x - b.w); val dy = maxOf(b.y - y, 0f, y - b.y - b.h)
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** "Links" or "Pointer"; "Smart focus" (before 0.2.7) is Links now. */
    fun mode(setting: String) = if (setting == "Pointer") "Pointer" else "Links"
}
