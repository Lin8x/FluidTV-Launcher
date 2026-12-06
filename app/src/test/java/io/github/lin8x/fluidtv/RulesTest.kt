package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.BackupRules
import io.github.lin8x.fluidtv.data.UpdateRules
import io.github.lin8x.fluidtv.data.UpdateRules.DAY
import io.github.lin8x.fluidtv.data.UpdateRules.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class UpdateRulesTest {
    @Test fun semverOrder() {
        assertTrue(UpdateRules.newer("0.2.0", "0.1.0")); assertTrue(UpdateRules.newer("v1.0.0", "0.9.9"))
        assertTrue(UpdateRules.newer("0.2.0", "0.2.0-beta.3")); assertTrue(UpdateRules.newer("0.2.0-beta.10", "0.2.0-beta.9"))
        assertFalse(UpdateRules.newer("0.1.0", "0.1.0")); assertFalse(UpdateRules.newer("0.1.9", "0.2.0"))
    }

    @Test fun updateFromThePreviousRelease() {
        val rels = listOf(Release("v0.2.0", false, false), Release("v0.1.0", false, false))
        assertEquals("v0.2.0", UpdateRules.pick(rels, "0.1.0", beta = false)?.tag)
    }

    @Test fun betaOnlyWhenAskedAndDraftsNever() {
        val rels = listOf(Release("v0.3.0-beta.1", false, true), Release("v0.4.0", true, false), Release("v0.2.0", false, false))
        assertEquals("v0.2.0", UpdateRules.pick(rels, "0.1.0", beta = false)?.tag)
        assertEquals("v0.3.0-beta.1", UpdateRules.pick(rels, "0.1.0", beta = true)?.tag)
    }

    @Test fun neverOffersARollback() {
        assertNull(UpdateRules.pick(listOf(Release("v0.1.0", false, false)), "0.2.0", beta = false))
        assertNull(UpdateRules.pick(listOf(Release("v0.2.0", false, false)), "0.2.0", beta = true))
    }

    @Test fun badChecksumIsRejected() {
        val apk = "real apk".toByteArray()
        val good = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
        val sums = "$good  FluidTV-arm64-v8a.apk\n0000  FluidTV-armeabi-v7a.apk\n"
        assertTrue(UpdateRules.matchesSums(sums, "FluidTV-arm64-v8a.apk", apk))
        assertFalse(UpdateRules.matchesSums(sums, "FluidTV-arm64-v8a.apk", "tampered".toByteArray()))
        assertFalse(UpdateRules.matchesSums(sums, "FluidTV-armeabi-v7a.apk", apk))
        assertFalse(UpdateRules.matchesSums(sums, "missing.apk", apk))
    }

    @Test fun dailyCheckTimer() {
        val t0 = 1_000_000_000L
        assertTrue(UpdateRules.checkDue(0, t0))
        assertFalse(UpdateRules.checkDue(t0, t0 + DAY - 1)); assertTrue(UpdateRules.checkDue(t0, t0 + DAY))
        assertTrue(UpdateRules.checkDue(t0, t0 - 5000))   // clock went backwards
    }
}

class BackupRulesTest {
    private val t0 = 1_700_000_000_000L

    @Test fun schedule() {
        assertTrue(BackupRules.due("Daily", 0, t0))
        assertFalse(BackupRules.due("Daily", t0, t0 + DAY / 2)); assertTrue(BackupRules.due("Daily", t0, t0 + DAY))
        assertFalse(BackupRules.due("Weekly", t0, t0 + 6 * DAY)); assertTrue(BackupRules.due("Weekly", t0, t0 + 7 * DAY))
        assertFalse(BackupRules.due("Off", 0, t0)); assertFalse(BackupRules.due("Every change", 0, t0))
    }

    @Test fun missedRunsAreCaughtUpOnce() {
        var last = t0; var runs = 0; var now = t0 + 10 * DAY    // the TV was off for ten days
        repeat(48) { if (BackupRules.due("Daily", last, now)) { runs++; last = now }; now += 3_600_000 }   // hourly checks for two days
        assertEquals(2, runs)   // one catch-up now, one a day later: not ten
    }

    @Test fun retentionKeepsTheNewest() {
        val names = (1..8).map { "fluidtv-2026-12-0${it}-120000.fluidbak" } + "sync-a.log"
        assertEquals(listOf("fluidtv-2026-12-03-120000.fluidbak", "fluidtv-2026-12-02-120000.fluidbak", "fluidtv-2026-12-01-120000.fluidbak"), BackupRules.prune(names, 5))
        assertTrue(BackupRules.prune(names, Int.MAX_VALUE).isEmpty())
        assertEquals(30, BackupRules.keepCount("Last 30")); assertEquals(5, BackupRules.keepCount("Last 5"))
    }
}
