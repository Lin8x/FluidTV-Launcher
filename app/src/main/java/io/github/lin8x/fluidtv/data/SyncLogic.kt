package io.github.lin8x.fluidtv.data

/**
 * The rules that decide which change wins when TVs sync. Plain Kotlin so they can be tested.
 *
 * Every change carries a hybrid logical clock time: the wall clock, but never earlier than any
 * change this TV has already seen. So a TV whose clock is behind still stamps its later edits
 * after the ones it has seen. Ties break on the TV id, so every TV picks the same winner no matter
 * in which order changes arrive. A deletion is just a change whose value is null.
 */
object SyncLogic {
    data class Stamp(val ts: Long, val tv: String) : Comparable<Stamp> {
        override fun compareTo(other: Stamp) = compareValuesBy(this, other, { it.ts }, { it.tv })
        override fun toString() = "$ts|$tv"
        companion object { fun parse(s: String): Stamp? = s.split('|').takeIf { it.size == 2 }?.let { Stamp(it[0].toLongOrNull() ?: return null, it[1]) } }
    }

    class Clock(var last: Long = 0) {
        /** Time for a new local change. */
        fun tick(wall: Long): Long { last = maxOf(wall, last + 1); return last }
        /** Remember a time seen in someone else's change. */
        fun see(ts: Long) { if (ts > last) last = ts }
    }

    /**
     * Should a change stamped [incoming] replace the value last written at [current]?
     * Duplicates (the same stamp twice) are ignored. With "This TV wins", keys this TV
     * wrote itself keep its value.
     */
    fun shouldApply(incoming: Stamp, current: Stamp?, me: String, thisTvWins: Boolean): Boolean {
        if (current == null) return true
        if (incoming == current) return false
        if (thisTvWins && current.tv == me && incoming.tv != me) return false
        return incoming > current
    }
}
