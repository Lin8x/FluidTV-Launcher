package io.github.lin8x.fluidtv.ui

import androidx.compose.runtime.Composable

// Placeholders for screens built in later phases.

@Composable fun OtherScreen(s: String) = Header(s, "Coming in a later phase")


fun Ctl.tvCount(): Int = 1

/** Phase 7 features (backups, sync, phone remote, server) register their actions here. */
object FeatureHooks { var install: (Ctl) -> Unit = {} ; fun install(c: Ctl) = install.invoke(c) }
