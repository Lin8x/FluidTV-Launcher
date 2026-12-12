package io.github.lin8x.fluidtv.data

import java.security.MessageDigest

/** Update decisions, kept free of Android so they can be tested. */
object UpdateRules {
    const val DAY = 86_400_000L

    private fun parts(v: String): Pair<List<Int>, String?> {
        val s = v.trim().removePrefix("v")
        val pre = s.substringAfter('-', "").ifEmpty { null }
        return s.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 } to pre
    }

    /** Semver order: 1.2.0 > 1.2.0-beta.3 > 1.2.0-beta.2 > 1.1.9. */
    fun newer(a: String, b: String): Boolean {
        val (x, xp) = parts(a); val (y, yp) = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        if (xp == yp) return false
        if (xp == null) return true
        if (yp == null) return false
        val xs = xp.split('.'); val ys = yp.split('.')
        for (i in 0 until maxOf(xs.size, ys.size)) {
            val p = xs.getOrNull(i) ?: return false; val q = ys.getOrNull(i) ?: return true
            val pn = p.toIntOrNull(); val qn = q.toIntOrNull()
            val c = if (pn != null && qn != null) pn.compareTo(qn) else p.compareTo(q)
            if (c != 0) return c > 0
        }
        return false
    }

    data class Release(val tag: String, val draft: Boolean, val pre: Boolean)

    /** The release to offer: newest non-draft (pre-releases only on Beta), and only if newer than what is installed. Never a rollback. */
    fun pick(releases: List<Release>, installed: String, beta: Boolean): Release? =
        releases.filter { !it.draft && (beta || !it.pre) }.maxWithOrNull { a, b -> if (newer(a.tag, b.tag)) 1 else if (newer(b.tag, a.tag)) -1 else 0 }
            ?.takeIf { newer(it.tag, installed) }

    /** True only when SHA256SUMS lists [name] with exactly this file's hash. */
    fun matchesSums(sums: String, name: String, bytes: ByteArray): Boolean {
        val want = sums.lines().map { it.trim().split(Regex("\\s+")) }.firstOrNull { it.size >= 2 && it.last().removePrefix("*") == name }?.first()?.lowercase() ?: return false
        val got = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return want == got
    }

    /** The daily check: due once a day, and again right away if the clock went backwards. */
    fun checkDue(last: Long, now: Long): Boolean = last <= 0 || now - last >= DAY || now < last
}

/** Backup schedule and retention. */
object BackupRules {
    val CHOICES = listOf("Every change", "Every 15 minutes", "Every hour", "Every 6 hours", "Daily", "Weekly", "Off")

    fun interval(how: String): Long = when (how) {
        "Every 15 minutes" -> 15 * 60_000L; "Every hour" -> 3_600_000L; "Every 6 hours" -> 6 * 3_600_000L
        "Daily" -> UpdateRules.DAY; "Weekly" -> 7 * UpdateRules.DAY; else -> 0L
    }

    /**
     * Is a scheduled backup due? A missed run (the TV was off) is caught up with one backup,
     * not one per missed day. Nothing changed since the last backup ([changed] <= [last]): skip it.
     */
    fun due(how: String, last: Long, now: Long, changed: Long = Long.MAX_VALUE): Boolean {
        val every = interval(how); if (every == 0L) return false
        if (last > 0 && changed <= last) return false
        return last <= 0 || now - last >= every || now < last
    }

    /** Which backup files to delete to keep the newest [keep]. Names sort by date (fluidtv-YYYY-MM-DD-HHMMSS). */
    fun prune(names: List<String>, keep: Int): List<String> =
        if (keep == Int.MAX_VALUE) emptyList() else names.filter { it.endsWith(".fluidbak") }.sortedDescending().drop(keep)

    fun keepCount(setting: String) = when (setting) { "Last 5" -> 5; "Forever" -> Int.MAX_VALUE; else -> 30 }
}

/**
 * When the background follows the focused tile. Only with the opt-in "Tint the background with the
 * focused app" ([enabled]); even then only while you move between tiles: coming back from an app,
 * opening a menu, or focus leaving the tiles (top bar, widgets) returns your wallpaper.
 * Focus never changes the accent, the theme or a tile's own colours.
 */
class FocusTint {
    /** The profile's "tintBg" setting. Off by default. */
    var enabled = false
        set(v) { field = v; if (!v) follows = false }

    var follows = false; private set
    private var lastKeyAt = Long.MIN_VALUE / 2

    /** A remote key was pressed at [t] (ms). */
    fun key(t: Long) { lastKeyAt = t }

    /** A tile gained (true) or lost (false) focus at [t]. Only a move the user just made counts. */
    fun tile(focused: Boolean, t: Long) {
        follows = enabled && focused && t - lastKeyAt <= USER_MS
    }

    /** Back from another app: focus comes back by itself, so show the wallpaper until the next move. */
    fun resumed() { follows = false; lastKeyAt = Long.MIN_VALUE / 2 }

    /** A menu or panel opened over the home screen. */
    fun layerOpened() { follows = false }

    companion object { const val USER_MS = 400L }
}

/** How often TVs sync (Settings › TVs and sync › How often to sync). */
object SyncRules {
    const val LIVE = 0L
    const val MANUAL = -1L
    val CHOICES = listOf("Live (about 1 second)", "Every 10 seconds", "Every minute", "Every 5 minutes", "Every 15 minutes", "Every 30 minutes", "Every hour", "Once a day", "Only when I press Sync now")

    /**
     * Milliseconds between syncs, [LIVE] (one long-polling connection to the server) or [MANUAL].
     * Without a server only backup places are left, and checking them more than once a minute
     * would just burn the box's network, so faster choices become every minute.
     */
    fun every(choice: String, server: Boolean): Long {
        val ms = when (choice) {
            "Live", "Live (about 1 second)" -> LIVE; "Every 10 seconds" -> 10_000L; "Every minute" -> 60_000L; "Every 5 minutes" -> 300_000L
            "Every 15 minutes" -> 900_000L; "Every 30 minutes" -> 1_800_000L; "Every hour" -> 3_600_000L
            "Once a day" -> 86_400_000L; "Only when I press Sync now" -> MANUAL; else -> LIVE
        }
        if (ms == MANUAL) return MANUAL
        return if (server) ms else maxOf(ms, 60_000L).let { if (ms == LIVE) 60_000L else it }
    }

    /** Waiting after failures: 2 s, 4 s, 8 s… up to a minute, so an offline server costs nothing. */
    fun backoff(fails: Int): Long = minOf(60_000L, 2_000L shl minOf(fails, 5))
}
