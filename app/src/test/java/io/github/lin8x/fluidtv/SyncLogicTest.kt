package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.SyncLogic
import io.github.lin8x.fluidtv.data.SyncLogic.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tiny model of a TV: settings, the last writer of each key, a clock, and an outbox that is
 * only emptied when delivery is confirmed (as the app keeps it on disk). The app uses the same
 * SyncLogic, so these tests pin the rules every TV follows.
 */
class Tv(val id: String, var skew: Long = 0, val thisTvWins: Boolean = false) {
    data class Change(val stamp: Stamp, val key: String, val value: String?)
    val values = HashMap<String, String?>(); val writers = HashMap<String, Stamp>()
    val clock = SyncLogic.Clock(); val outbox = ArrayList<Change>()
    fun edit(key: String, value: String?, wall: Long) {
        val c = Change(Stamp(clock.tick(wall + skew), id), key, value)
        values[key] = value; writers[key] = c.stamp; outbox += c
    }
    fun receive(c: Change) {
        clock.see(c.stamp.ts)
        if (SyncLogic.shouldApply(c.stamp, writers[c.key], id, thisTvWins)) { values[c.key] = c.value; writers[c.key] = c.stamp }
    }
    /** Sends the outbox; [delivered] false models a restart before the server's answer came back. */
    fun sendTo(other: Tv, delivered: Boolean = true) { outbox.toList().forEach(other::receive); if (delivered) outbox.clear() }
}

class SyncLogicTest {
    @Test fun twoTvsEditingOfflineConverge() {
        val a = Tv("a"); val b = Tv("b")
        a.edit("mode", "X", 1000); b.edit("mode", "P", 2000)       // both offline
        a.edit("theme", "Light", 1500); b.edit("acc", "3", 1600)    // different keys merge
        a.sendTo(b); b.sendTo(a)
        assertEquals(a.values, b.values)
        assertEquals("P", a.values["mode"])                         // newest wins
        assertEquals("Light", b.values["theme"]); assertEquals("3", a.values["acc"])
    }

    @Test fun orderOfDeliveryDoesNotMatter() {
        val a = Tv("a"); val b = Tv("b"); val c = Tv("c")
        a.edit("k", "1", 100); b.edit("k", "2", 100); c.edit("k", "3", 100)   // same wall time: TV id breaks the tie
        val changes = (a.outbox + b.outbox + c.outbox)
        val x = Tv("x"); changes.forEach(x::receive)
        val y = Tv("y"); changes.reversed().forEach(y::receive)
        assertEquals(x.values, y.values); assertEquals("3", x.values["k"])
    }

    @Test fun deleteVersusEdit() {
        val a = Tv("a"); val b = Tv("b")
        a.edit("row", "Games", 0); a.sendTo(b)
        a.edit("row", null, 1000)           // a deletes
        b.edit("row", "Games 2", 2000)      // b edits later
        a.sendTo(b); b.sendTo(a)
        assertEquals("Games 2", a.values["row"]); assertEquals(a.values, b.values)
        b.edit("row", null, 3000); b.sendTo(a)   // a later delete wins too
        assertNull(a.values["row"]); assertTrue(a.values.containsKey("row"))
    }

    @Test fun clockSkewCannotUndoAChangeYouHaveSeen() {
        val fast = Tv("a", skew = 3_600_000); val slow = Tv("b", skew = -3_600_000)
        fast.edit("pins", "YouTube", 10_000); fast.sendTo(slow)
        slow.edit("pins", "Jellyfin", 20_000)    // its wall clock is two hours behind, but it saw the change
        slow.sendTo(fast)
        assertEquals("Jellyfin", fast.values["pins"]); assertEquals(fast.values, slow.values)
    }

    @Test fun duplicateDeliveryIsHarmless() {
        val a = Tv("a"); val b = Tv("b")
        a.edit("k", "1", 10); a.edit("k", "2", 20)
        repeat(3) { a.sendTo(b, delivered = false) }   // resent after restarts
        b.edit("k", "3", 30); a.sendTo(b)
        assertEquals("3", b.values["k"])
    }

    @Test fun restartMidSyncLosesNothing() {
        val a = Tv("a"); val b = Tv("b")
        a.edit("k1", "v1", 10); a.edit("k2", "v2", 11)
        a.sendTo(b, delivered = false)     // the TV restarted before the answer: outbox is kept
        assertEquals(2, a.outbox.size)
        val c = Tv("c"); a.sendTo(c)        // the next sync delivers everything again
        assertEquals("v1", c.values["k1"]); assertEquals("v2", c.values["k2"]); assertTrue(a.outbox.isEmpty())
    }

    @Test fun thisTvWinsKeepsItsOwnChanges() {
        val a = Tv("a", thisTvWins = true); val b = Tv("b")
        a.edit("look", "Neon", 10); b.edit("look", "Glass", 20); b.edit("other", "x", 21)
        b.sendTo(a)
        assertEquals("Neon", a.values["look"]); assertEquals("x", a.values["other"])
    }

    @Test fun stampsRoundTrip() {
        assertEquals(Stamp(5, "a|b".substringBefore('|')), Stamp.parse("5|a"))
        assertNull(Stamp.parse("nope")); assertFalse(SyncLogic.shouldApply(Stamp(1, "a"), Stamp(1, "a"), "x", false))
    }
}
