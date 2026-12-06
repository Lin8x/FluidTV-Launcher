package io.github.lin8x.fluidtv.feature

import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import io.github.lin8x.fluidtv.BuildConfig
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URL

/**
 * Updates from GitHub releases, F-Droid, or your FluidTV server. A downloaded APK is checked against
 * the release's SHA256SUMS; Android then refuses it unless it is signed with the same key as this app.
 */
object Update {
    data class Rel(val tag: String, val notes: String, val apk: String?, val sums: String?)
    var latest by mutableStateOf<Rel?>(null)
    var state by mutableStateOf("Not checked yet")

    private fun newer(a: String, b: String): Boolean {
        val x = a.removePrefix("v").split('.', '-').mapNotNull { it.toIntOrNull() }
        val y = b.removePrefix("v").split('.', '-').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }

    fun check(ctl: Ctl, quiet: Boolean = false) {
        when (ctl.D("updSrc").s()) {
            "F-Droid" -> { if (!quiet) runCatching { ctl.activity?.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=io.github.lin8x.fluidtv")).setPackage("org.fdroid.fdroid")) }.onFailure { ctl.toast("F-Droid is not installed") }; return }
        }
        state = "Checking…"
        ctl.scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val tor = ctl.D("updTor").b()
                    val txt = if (ctl.D("updSrc").s() == "My FluidTV server") get(ctl, ctl.D("server.url").s().trimEnd('/') + "/api/update/releases", tor)
                        else get(ctl, "https://api.github.com/repos/Lin8x/FluidTV-Launcher/releases?per_page=10", tor)
                    val beta = ctl.D("channel").s() == "Beta"
                    val rel = JSON.parseToJsonElement(txt).jsonArray.map { it.jsonObject }
                        .firstOrNull { !(it["draft"]?.jsonPrimitive?.content == "true") && (beta || it["prerelease"]?.jsonPrimitive?.content != "true") } ?: return@runCatching null
                    val assets = rel["assets"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content to it.jsonObject["browser_download_url"]!!.jsonPrimitive.content }
                    val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: ""
                    val apk = assets.firstOrNull { it.first.endsWith(".apk") && it.first.contains(abi) } ?: assets.firstOrNull { it.first.endsWith(".apk") && it.first.contains("universal") } ?: assets.firstOrNull { it.first.endsWith(".apk") }
                    Rel(rel["tag_name"]!!.jsonPrimitive.content, rel["body"]?.jsonPrimitive?.content ?: "", apk?.second, assets.firstOrNull { it.first == "SHA256SUMS" }?.second)
                }
            }
            r.onSuccess { rel ->
                latest = rel?.takeIf { newer(it.tag, BuildConfig.VERSION_NAME) }
                state = if (latest != null) "FluidTV ${latest!!.tag.removePrefix("v")} is available" else "You are on the latest version of the ${ctl.D("channel").s()} channel"
                if (!quiet) ctl.toast(state)
            }.onFailure { state = "Could not check: ${it.message}"; if (!quiet) ctl.toast(state) }
        }
    }

    fun install(ctl: Ctl) {
        val rel = latest ?: return
        val url = rel.apk ?: run { ctl.toast("That release has no APK for this TV"); return }
        state = "Downloading ${rel.tag}…"
        ctl.scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val tor = ctl.D("updTor").b()
                    val f = File(ctl.ctx.cacheDir, "update.apk")
                    Net.open(URL(url), ctl, tor).getInputStream().use { i -> f.outputStream().use { i.copyTo(it) } }
                    if (rel.sums != null) {
                        val sums = get(ctl, rel.sums, tor)
                        val want = sums.lines().firstOrNull { it.trim().endsWith(url.substringAfterLast('/')) }?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.lowercase()
                        val got = Crypto.hex(java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()))
                        if (want == null || want != got) { f.delete(); error("The download does not match SHA256SUMS") }
                    }
                    f
                }
            }
            r.onSuccess { f ->
                state = "Ready to install"
                val uri = FileProvider.getUriForFile(ctl.ctx, ctl.ctx.packageName + ".files", f)
                runCatching { ctl.activity?.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { ctl.toast("Allow \"Install unknown apps\" for FluidTV first") }
            }.onFailure { state = it.message ?: "Download failed"; ctl.toast(state) }
        }
    }

    private fun get(ctl: Ctl, url: String, tor: Boolean): String {
        val c = Net.open(URL(url), ctl, tor); c.connectTimeout = 15_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "FluidTV"); c.setRequestProperty("Accept", "application/vnd.github+json")
        return c.getInputStream().bufferedReader().use { it.readText() }
    }
}
