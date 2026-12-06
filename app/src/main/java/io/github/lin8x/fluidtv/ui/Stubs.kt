package io.github.lin8x.fluidtv.ui

import androidx.compose.runtime.Composable

// Placeholders for screens built in later phases.

@Composable fun OtherScreen(s: String) = Header(s, "Coming in a later phase")

@Composable fun RecIndicator() {}

fun Ctl.screenshot() = toast("Screenshots arrive in a later phase")
fun Ctl.toggleRecording() = toast("Recording arrives in a later phase")
fun Ctl.toggleSecure() = setSecure(!D("sec").let { it is kotlinx.serialization.json.JsonPrimitive && it.content != "0" })
fun Ctl.setSecure(on: Boolean) { set("D.sec", if (on) 1 else 0) }
fun Ctl.tvCount(): Int = 1
