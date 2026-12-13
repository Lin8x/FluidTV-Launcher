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
        assertTrue(BackupRules.due("Every 15 minutes", t0, t0 + 15 * 60_000L)); assertFalse(BackupRules.due("Every 6 hours", t0, t0 + 5 * 3_600_000L))
        // Nothing changed since the last backup: skip it, however long ago that was.
        assertFalse(BackupRules.due("Every hour", t0, t0 + DAY, changed = t0 - 1)); assertTrue(BackupRules.due("Every hour", t0, t0 + DAY, changed = t0 + 5))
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

class FocusTintTest {
    private fun on() = io.github.lin8x.fluidtv.data.FocusTint().apply { enabled = true }

    @Test fun offByDefaultSoFocusNeverTints() {
        val f = io.github.lin8x.fluidtv.data.FocusTint()
        f.key(1000); f.tile(true, 1010); assertFalse("the background must not follow focus unless turned on", f.follows)
        assertEquals(0, io.github.lin8x.fluidtv.data.defS()["tintBg"].let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() })
    }

    @Test fun focusingDifferentTilesLeavesTheThemeColoursAlone() {
        // The theme is built without the focused app's colour, so every tile gives the same accent,
        // ring and background, also for a profile that used "Match app" before 0.2.5 (acc 6).
        for (acc in listOf(0, 3, io.github.lin8x.fluidtv.data.ACC_MATCH)) {
            val s = io.github.lin8x.fluidtv.data.defS().let { kotlinx.serialization.json.JsonObject(it + ("acc" to kotlinx.serialization.json.JsonPrimitive(acc))) }
            val looks = listOf(null, androidx.compose.ui.graphics.Color.Red, androidx.compose.ui.graphics.Color.Green, androidx.compose.ui.graphics.Color.Blue)
                .map { io.github.lin8x.fluidtv.ui.buildLook(s, it, lowRam = false) }
            looks.forEach { l ->
                assertEquals(looks[0].acc, l.acc); assertEquals(looks[0].ring, l.ring)
                assertEquals(looks[0].tbg, l.tbg); assertEquals(looks[0].sel, l.sel)
            }
        }
        assertEquals("no \"Match app\" accent any more", io.github.lin8x.fluidtv.data.ACCENTS.size, io.github.lin8x.fluidtv.data.ACCENT_NAMES.size)
    }

    @Test fun followsOnlyMovesTheUserMakes() {
        val f = on()
        f.tile(true, 1000); assertFalse("focus restored by itself must not tint", f.follows)
        f.key(2000); f.tile(true, 2050); assertTrue(f.follows)
    }

    @Test fun leavingTilesComingBackOrAMenuReturnsToTheWallpaper() {
        val f = on()
        f.key(10); f.tile(true, 20); assertTrue(f.follows)
        f.tile(false, 30); assertFalse("focus left the tiles", f.follows)
        f.key(40); f.tile(true, 50); f.layerOpened(); assertFalse("a menu opened", f.follows)
        f.key(60); f.tile(true, 70); f.resumed(); assertFalse("back from an app", f.follows)
        f.tile(true, 80); assertFalse("focus restored after resume", f.follows)
        f.key(5000); f.tile(true, 5100); assertTrue("the next move follows again", f.follows)
        f.enabled = false; assertFalse("turning the setting off stops it at once", f.follows)
    }
}

class SyncRulesTest {
    private val R = io.github.lin8x.fluidtv.data.SyncRules
    @Test fun liveNeedsAServer() {
        assertEquals(R.LIVE, R.every("Live", server = true))
        assertEquals(60_000L, R.every("Live", server = false))
        assertEquals(60_000L, R.every("Every 10 seconds", server = false))
        assertEquals(10_000L, R.every("Every 10 seconds", server = true))
        assertEquals(86_400_000L, R.every("Once a day", server = false))
        assertEquals(R.MANUAL, R.every("Only when I press Sync now", server = true))
        R.CHOICES.forEach { assertTrue(it, R.every(it, true) == R.LIVE || R.every(it, true) == R.MANUAL || R.every(it, true) >= 10_000L) }
    }
    @Test fun backoffGrowsAndCaps() {
        assertEquals(2_000L, R.backoff(0)); assertEquals(4_000L, R.backoff(1)); assertEquals(60_000L, R.backoff(10))
    }
}

class LinkTest {
    private val L = io.github.lin8x.fluidtv.feature.Link
    @Test fun matchCodeIsTheSameAsTheServers() {
        // Same vectors as the server's tests (SHA-256 of "fluidtv-match:<fp>:<secret>").
        assertEquals("482405", L.matchCode("fp1", "s1"))
        assertEquals("850428", L.matchCode("35f71033", "abc"))
    }
    @Test fun adbCommandsNameThisTv() {
        // With an emulator also connected, a bare "adb shell" fails with "more than one device/emulator".
        assertEquals("adb -s 192.168.1.41:5555", io.github.lin8x.fluidtv.feature.Perms.adbCmd("192.168.1.41"))
        assertEquals("adb", io.github.lin8x.fluidtv.feature.Perms.adbCmd(""))
        assertTrue(io.github.lin8x.fluidtv.ui.adbCommand("192.168.1.41").endsWith("| bash -s -- --ip 192.168.1.41"))
        assertTrue(io.github.lin8x.fluidtv.ui.adbCommand("192.168.1.41", replace = true).endsWith("| bash -s -- --ip 192.168.1.41 --replace"))
        assertTrue(io.github.lin8x.fluidtv.ui.adbCommand("", undo = true).endsWith("| bash -s -- --undo"))
    }
    @Test fun signsTheSameMessageAsTheServerChecks() {
        // server/proof.go: "fluidtv-auth-v1\n" + id + "\n" + nonce + "\n" + certFP
        assertEquals("fluidtv-auth-v1\ntv1\n123.abc.def\n35f7", L.proofMessage("tv1", "123.abc.def", "35f7").decodeToString())
    }
    @Test fun readsAPairingLink() {
        val i = L.parse("fluidtv://pair?v=1&a=https%3A%2F%2F192.168.1.20%3A8686&a=https%3A%2F%2Ffluidtv.example.com%3A8686&c=381466&f=35F7AB&s=abc&n=Den+server")!!
        assertEquals(listOf("https://192.168.1.20:8686", "https://fluidtv.example.com:8686"), i.addresses)
        assertEquals("381466", i.code); assertEquals("35f7ab", i.fp); assertEquals("abc", i.secret); assertEquals("Den server", i.name)
        assertNull(L.parse("https://example.com/pair?c=1"))
    }
}

class RowAlignmentTest {
    // 1920 wide, inset 96, tiles 270 wide with a 42 gap (the Fluid defaults at 1.5 px per unit).
    private fun d(offset: Float, size: Float = 270f) = io.github.lin8x.fluidtv.ui.rowScrollDistance(offset, size, container = 1920f, inset = 96f, gap = 42f)

    @Test fun aTileThatFitsDoesntScrollTheRow() {
        assertEquals(0f, d(96f)) // the first tile, at the inset
        assertEquals(0f, d(96f + 4 * 312f)) // the fifth: ends at 1614, inside 1824
    }

    @Test fun scrollingRightMovesByWholeTilesSoTheLeftTileSitsOnTheInset() {
        val offset = 96f + 5 * 312f // the sixth tile would end at 1926, past the right inset
        val dist = d(offset)
        assertTrue(dist > 0f)
        assertEquals("a whole number of tiles", 0f, dist % 312f)
        assertTrue("now inside the right inset", offset - dist + 270f <= 1920f - 96f)
    }

    @Test fun aSlideUnderWayFinishesOnTheGrid() {
        // Compose asks again on every frame of the slide; the answer must keep the same target.
        val target = 96f + 4 * 312f
        listOf(1854f, 1788.5f, 1672.5f, 1565.8f, 1487.2f, 1400f).forEach { o -> assertEquals("at $o", target, o - d(o), .01f) }
        assertEquals(0f, d(target))
    }

    @Test fun goingBackLandsTheFirstTileExactlyOnTheInset() {
        assertEquals(-396f, d(-300f)) // scrolled off to the left: comes back to x = 96
        assertEquals(-28f, d(68f)) // partly under the inset: never left cut off
    }

    @Test fun aTileWiderThanTheRowStartsAtTheInset() {
        assertEquals(304f, d(400f, 1800f))
    }
}
