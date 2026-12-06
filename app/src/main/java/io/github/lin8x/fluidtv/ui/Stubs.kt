package io.github.lin8x.fluidtv.ui

import androidx.compose.runtime.Composable

// Placeholders for screens built in later phases.

@Composable fun OtherScreen(s: String) = Header(s, "Coming in a later phase")



/** Phase 7 features (backups, sync, phone remote, server) register their actions here. */
object FeatureHooks {
    fun install(c: Ctl) {
        c.installBackupActs(); c.installSyncActs(); io.github.lin8x.fluidtv.feature.Share.install(c)
        if (c.D("phones").toString().length > 2 && c.D("ph.remote").toString() != "0") io.github.lin8x.fluidtv.feature.Remote.start(c)
    }
}
