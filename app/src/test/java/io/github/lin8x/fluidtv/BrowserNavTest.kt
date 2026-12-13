package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.BrowserNav
import io.github.lin8x.fluidtv.data.BrowserNav.Box
import io.github.lin8x.fluidtv.data.BrowserNav.Dir
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserNavTest {
    // A page like the mockup: a nav row, a search box, two paragraphs of links, a 3×2 card grid.
    private val nav = listOf(Box(500f, 40f, 60f, 24f), Box(590f, 40f, 60f, 24f), Box(680f, 40f, 80f, 24f), Box(790f, 34f, 90f, 36f))
    private val search = Box(140f, 100f, 420f, 44f)
    private val cards = (0 until 6).map { i -> Box(140f + (i % 3) * 330f, 400f + (i / 3) * 200f, 310f, 180f) }
    private val page = nav + search + cards

    @Test fun rightMovesAlongTheRow() {
        assertEquals(1, BrowserNav.pick(nav[0], page, Dir.RIGHT, self = 0))
        assertEquals(3, BrowserNav.pick(nav[2], page, Dir.RIGHT, self = 2))
    }

    @Test fun downPrefersWhatsBelowOverWhatsFarAside() {
        // From the search box, Down goes to the first card under it, not a card off to the right.
        assertEquals(page.indexOf(cards[0]), BrowserNav.pick(search, page, Dir.DOWN, self = page.indexOf(search)))
        // From the middle card, Down goes to the middle card below.
        assertEquals(page.indexOf(cards[4]), BrowserNav.pick(cards[1], page, Dir.DOWN, self = page.indexOf(cards[1])))
    }

    @Test fun nothingFurtherMeansScroll() {
        assertEquals(-1, BrowserNav.pick(cards[5], page, Dir.DOWN, self = page.indexOf(cards[5])))
        assertEquals(-1, BrowserNav.pick(cards[3], page, Dir.LEFT, self = page.indexOf(cards[3])))
    }

    @Test fun upFromTheFirstRowFindsNothingSoTheToolbarOpens() {
        assertEquals(-1, BrowserNav.pick(nav[0], page, Dir.UP, self = 0))
    }

    @Test fun switchingFromThePointerLandsOnTheNearestElement() {
        assertEquals(page.indexOf(cards[1]), BrowserNav.nearest(640f, 500f, page)) // inside a card
        assertEquals(page.indexOf(search), BrowserNav.nearest(300f, 160f, page)) // just under the search box
        assertEquals(-1, BrowserNav.nearest(10f, 10f, page.map { it.copy(y = it.y + 2000f) }, viewH = 720f)) // nothing on screen
    }

    @Test fun smartFocusBecomesLinks() {
        assertEquals("Links", BrowserNav.mode("Smart focus"))
        assertEquals("Links", BrowserNav.mode("Links"))
        assertEquals("Pointer", BrowserNav.mode("Pointer"))
    }
}
