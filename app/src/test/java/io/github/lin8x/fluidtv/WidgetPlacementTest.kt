package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.PRESETS
import io.github.lin8x.fluidtv.data.WID
import io.github.lin8x.fluidtv.data.defS
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.data.withPreset
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Switching layouts and looks must never add, move or remove widgets (they're placed per widget). */
class WidgetPlacementTest {
    private fun placements(s: JsonObject): Map<String, String> = WID.keys.associateWith { k -> s["wd"]?.obj()?.get(k).s("Off") }

    @Test fun everyModeAndLookKeepsWidgets() {
        // Start from the defaults plus a few widgets the user moved themselves.
        var s = defS().with("wd.weather", js("Off")).with("wd.network", js("Home row")).with("wd.clock", js("Top area"))
        val before = placements(s)
        for (mode in listOf("Fluid", "X", "P", "S")) {
            s = s.with("mode", js(mode))
            for ((name, p) in PRESETS) {
                s = withPreset(s, p.v, name)
                assertEquals("$mode mode with the $name look changed the widgets", before, placements(s))
            }
        }
    }

    @Test fun aSavedLookWithWidgetsInItStillLeavesThemAlone() {
        val s = defS().with("wd.playing", js("Off"))
        val mine = JsonObject(PRESETS.values.first().v + ("wd" to JsonObject(mapOf("playing" to js("Home row")))))
        assertEquals(placements(s), placements(withPreset(s, mine, "Mine")))
    }
}
