package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement

// Phase 2 placeholders; replaced screen by screen in later phases.

@Composable
fun HomeScreen() {
    val ctl = LocalCtl.current
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 52.u, end = 52.u, top = 22.u), horizontalArrangement = Arrangement.End) { TopWidgets() }
        Column(Modifier.padding(top = 120.u)) {
            ctl.homeCats().forEach { r ->
                T(r.n, 19, 700, modifier = Modifier.padding(start = 64.u))
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 64.u, vertical = 16.u), horizontalArrangement = Arrangement.spacedBy(20.u)) {
                    items(r.it, key = { it }) { id -> Chip(ctl.nm(id), "t${r.ci}_$id", onClick = { ctl.item(id)?.let(ctl::launch) }) }
                }
            }
        }
    }
}

@Composable fun OtherScreen(s: String) = Header(s, "Coming in a later phase")

@Composable
fun LayerView(l: Layer) {
    val ctl = LocalCtl.current
    CardBox(l.t, "Coming in a later phase") { Btn("Close", "x", def = true) { ctl.pop() } }
}

@Composable fun RecIndicator() {}

object SettingsModel { fun groupOf(name: String): Int = 0 }
