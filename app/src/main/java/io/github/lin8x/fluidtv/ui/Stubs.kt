package io.github.lin8x.fluidtv.ui

import androidx.compose.runtime.Composable

/** A screen name FluidTV doesn't know (an old link or a typo in an intent): go home instead of a blank page. */
@Composable fun OtherScreen(@Suppress("UNUSED_PARAMETER") s: String) {
    val ctl = LocalCtl.current
    androidx.compose.runtime.LaunchedEffect(s) { ctl.goHome() }
}



/** Phase 7 features (backups, sync, phone remote, server) register their actions here. */
object FeatureHooks {
    fun install(c: Ctl) {
        c.installBackupActs(); c.installSyncActs(); io.github.lin8x.fluidtv.feature.Share.install(c)
        if (c.D("phones").toString().length > 2 && c.D("ph.remote").toString() != "0") io.github.lin8x.fluidtv.feature.Remote.start(c)
    }
}
