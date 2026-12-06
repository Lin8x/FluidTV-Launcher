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
    fun interval(how: String): Long = when (how) { "Daily" -> UpdateRules.DAY; "Weekly" -> 7 * UpdateRules.DAY; else -> 0L }

    /**
     * Is a scheduled backup due? A missed run (the TV was off) is caught up with one backup,
     * not one per missed day.
     */
    fun due(how: String, last: Long, now: Long): Boolean {
        val every = interval(how); if (every == 0L) return false
        return last <= 0 || now - last >= every || now < last
    }

    /** Which backup files to delete to keep the newest [keep]. Names sort by date (fluidtv-YYYY-MM-DD-HHMMSS). */
    fun prune(names: List<String>, keep: Int): List<String> =
        if (keep == Int.MAX_VALUE) emptyList() else names.filter { it.endsWith(".fluidbak") }.sortedDescending().drop(keep)

    fun keepCount(setting: String) = when (setting) { "Last 5" -> 5; "Forever" -> Int.MAX_VALUE; else -> 30 }
}
