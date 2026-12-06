package io.github.lin8x.fluidtv.feature

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Next event from an iCal (.ics) link, for the Calendar widget. TV boxes have no calendar app of their own. */
object Cal {
    fun next(ics: String, now: Long = System.currentTimeMillis()): Pair<String, String>? {
        val unfolded = ics.replace(Regex("\r?\n[ \t]"), "")
        val events = unfolded.split("BEGIN:VEVENT").drop(1).mapNotNull { e ->
            val start = Regex("""DTSTART([^:\r\n]*):([0-9TZ]+)""").find(e) ?: return@mapNotNull null
            val title = Regex("""SUMMARY[^:\r\n]*:(.*)""").find(e)?.groupValues?.get(1)?.trim()?.replace("\\,", ",") ?: "Event"
            val t = parse(start.groupValues[2], start.groupValues[1]) ?: return@mapNotNull null
            t to title
        }.filter { it.first >= now - 3_600_000 }.sortedBy { it.first }
        val (t, title) = events.firstOrNull() ?: return null
        val c = Calendar.getInstance().apply { timeInMillis = t }
        val today = Calendar.getInstance()
        val day = when {
            c.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) && c.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> "Today"
            else -> SimpleDateFormat("EEE", Locale.getDefault()).format(c.time)
        }
        return "$day · " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(c.time) to title
    }

    private fun parse(v: String, params: String): Long? = runCatching {
        when {
            v.length == 8 -> SimpleDateFormat("yyyyMMdd", Locale.US).parse(v)!!.time
            v.endsWith("Z") -> SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(v)!!.time
            else -> SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US).apply {
                Regex("TZID=([^;:]+)").find(params)?.groupValues?.get(1)?.let { timeZone = TimeZone.getTimeZone(it) }
            }.parse(v)!!.time
        }
    }.getOrNull()
}
