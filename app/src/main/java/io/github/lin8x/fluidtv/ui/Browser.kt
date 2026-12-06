package io.github.lin8x.fluidtv.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent as AKey
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import kotlinx.serialization.json.JsonArray
import java.io.ByteArrayInputStream

/** Common ad and tracker domains, matched by suffix. Small on purpose: it runs on 1 GB boxes. */
private val BLOCK = setOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com", "googletagservices.com",
    "adservice.google.com", "pagead2.googlesyndication.com", "connect.facebook.net", "scorecardresearch.com", "adnxs.com", "criteo.com", "criteo.net",
    "taboola.com", "outbrain.com", "amazon-adsystem.com", "quantserve.com", "hotjar.com", "mixpanel.com", "segment.io", "segment.com", "branch.io",
    "appsflyer.com", "adsrvr.org", "rubiconproject.com", "pubmatic.com", "openx.net", "casalemedia.com", "moatads.com", "doubleverify.com",
    "chartbeat.com", "chartbeat.net", "adform.net", "smartadserver.com", "teads.tv", "yieldmo.com", "media.net", "zedo.com", "advertising.com",
    "bidswitch.net", "3lift.com", "sharethrough.com", "indexww.com", "lijit.com", "sovrn.com", "gumgum.com", "adroll.com", "bluekai.com",
    "krxd.net", "exelator.com", "everesttech.net", "demdex.net", "omtrdc.net", "2mdn.net", "imasdk.googleapis.com", "ads-twitter.com",
    "analytics.twitter.com", "static.ads-twitter.com", "bat.bing.com", "clarity.ms", "newrelic.com", "nr-data.net", "fullstory.com",
    "optimizely.com", "crwdcntrl.net", "rlcdn.com", "tapad.com", "agkn.com", "mathtag.com", "contextweb.com", "serving-sys.com", "popads.net", "propellerads.com",
)

private fun blocked(host: String?): Boolean { val h = host ?: return false; return BLOCK.any { h == it || h.endsWith(".$it") } }

class BrowserState {
    var url by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
    var blockedCount by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var bar by mutableStateOf(true)
    var cx by mutableStateOf(480f); var cy by mutableStateOf(270f)
    var web: WebView? = null
}

private const val READER_JS = """(function(){var a=document.querySelector('article')||document.querySelector('main')||document.body;var t=document.title;
var ps=[].slice.call(a.querySelectorAll('h1,h2,h3,p,li,blockquote')).map(function(e){return '<'+e.tagName.toLowerCase()+'>'+e.innerText.replace(/</g,'&lt;')+'</'+e.tagName.toLowerCase()+'>'}).join('');
return '<html><head><meta name=viewport content="width=device-width"><style>body{font:26px/1.6 sans-serif;max-width:900px;margin:40px auto;background:#101318;color:#eef1f8;padding:0 30px}h1,h2,h3{line-height:1.2}</style></head><body><h1>'+t+'</h1>'+ps+'</body></html>'})()"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val st = ctl.browser
    ctl.browserUrl?.let { st.url = it; ctl.browserUrl = null; st.bar = it.isEmpty() }
    val priv = ctl.D("br.priv").b() || ctl.bool("incog")
    SideEffect {
        ctl.screenBack = {
            val w = st.web
            when {
                ctl.scr != "browser" -> false
                w != null && st.url != null && w.canGoBack() -> { w.goBack(); true }
                st.url != null -> { st.url = null; true }
                else -> false
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (priv || ctl.bool("clearExit")) { st.web?.clearHistory(); st.web?.clearCache(true); CookieManager.getInstance().removeAllCookies(null); android.webkit.WebStorage.getInstance().deleteAllData() }
            st.web?.destroy(); st.web = null; st.url = null
        }
    }
    Box(Modifier.fillMaxSize().background(look.tbg)) {
        val url = st.url
        if (url == null) StartPage(st) else {
            val fr = remember { FocusRequester() }
            val pointer = ctl.D("br.nav").s() == "Pointer"
            val dens = LocalDensity.current.density
            AndroidView(factory = { c ->
                WebView(c).apply {
                    st.web = this
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = !priv; settings.mediaPlaybackRequiresUserGesture = false
                    settings.textZoom = ctl.D("br.zoom").i(125); settings.loadWithOverviewMode = true; settings.useWideViewPort = true
                    settings.cacheMode = if (priv) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                    settings.setSupportMultipleWindows(false)
                    CookieManager.getInstance().setAcceptCookie(!priv)
                    isFocusable = true; isFocusableInTouchMode = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                            if ((ctl.D("br.ads").b() || ctl.bool("ads")) && blocked(r.url.host)) { st.blockedCount++; return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) }
                            return null
                        }
                        override fun onPageStarted(v: WebView, u: String?, f: Bitmap?) { st.loading = true }
                        // A page that runs out of memory must not take the launcher down with it.
                        override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                            (v.parent as? android.view.ViewGroup)?.removeView(v); v.destroy()
                            if (st.web === v) st.web = null
                            st.url = null; ctl.toast("That page used too much memory and was closed")
                            return true
                        }
                        override fun onPageFinished(v: WebView, u: String?) { st.loading = false; st.title = v.title ?: ""; if (u != null && !u.startsWith("data:")) st.url = u }
                    }
                    loadUrl(url)
                }
            }, modifier = Modifier.fillMaxSize().padding(top = if (st.bar) 90.u else 0.u).focusRequester(fr).focusable()
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    if (code == AKey.KEYCODE_MENU) { if (e.type == KeyEventType.KeyUp) st.bar = !st.bar; return@onPreviewKeyEvent true }
                    if (!pointer) return@onPreviewKeyEvent false
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent code in AKey.KEYCODE_DPAD_UP..AKey.KEYCODE_DPAD_CENTER
                    val w = st.web ?: return@onPreviewKeyEvent false
                    val step = 24f * (1 + minOf(e.nativeKeyEvent.repeatCount, 6))
                    when (code) {
                        AKey.KEYCODE_DPAD_LEFT -> st.cx = (st.cx - step).coerceAtLeast(0f)
                        AKey.KEYCODE_DPAD_RIGHT -> st.cx = (st.cx + step).coerceAtMost(w.width / dens / .75f * .75f)
                        AKey.KEYCODE_DPAD_UP -> if (st.cy <= 20f) w.scrollBy(0, -(200 * dens).toInt()) else st.cy -= step
                        AKey.KEYCODE_DPAD_DOWN -> if (st.cy * dens >= w.height - 40 * dens) w.scrollBy(0, (200 * dens).toInt()) else st.cy += step
                        AKey.KEYCODE_DPAD_CENTER, AKey.KEYCODE_ENTER -> {
                            val t = SystemClock.uptimeMillis(); val x = st.cx * dens; val y = st.cy * dens
                            w.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
                            w.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0))
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                })
            if (pointer) Box(Modifier.offset(st.cx.dp_(), (st.cy + if (st.bar) 67.5f else 0f).dp_()).size(22.u).clip(CircleShape).background(look.acc.copy(alpha = .85f)))
            androidx.compose.runtime.LaunchedEffect(url) { runCatching { fr.requestFocus() } }
        }
        if (st.bar || url == null) BrowserBar(st)
    }
}

private fun Float.dp_() = androidx.compose.ui.unit.Dp(this)

@Composable
private fun BrowserBar(st: BrowserState) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    Row(Modifier.fillMaxWidth().background(look.tbg).padding(horizontal = 40.u, vertical = 18.u), horizontalArrangement = Arrangement.spacedBy(12.u), verticalAlignment = Alignment.CenterVertically) {
        Chip("‹", "bback") { ctl.back() }
        var f by remember { mutableStateOf(false) }
        Row(Modifier.weight(1f).tv("burl", {
            ctl.push("kb", "t" to "Search ${ctl.D("br.engine").s()} or type a web address", "v" to "", "url" to true, "cb" to { q: String ->
                val t = q.trim(); if (t.isNotEmpty()) { st.url = if (Regex("^[\\w-]+(\\.[\\w-]+)+(/.*)?$").matches(t) || t.startsWith("http")) (if (t.startsWith("http")) t else "https://$t") else searchUrl(ctl, t); st.web?.loadUrl(st.url!!) }
            })
        }, def = st.url == null, onFocus = { f = it }).height(52.u).clip(CircleShape).background(if (f) look.sel else look.card).padding(horizontal = 20.u),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Glyph("search", Modifier.size(20.u), if (f) look.selfg else look.tmut)
            T(st.url?.let { st.title.ifEmpty { it } } ?: "Search ${ctl.D("br.engine").s()} or type a web address", 16, 600, if (f) look.selfg else look.tmut)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.u)) {
            Glyph("shield", Modifier.size(20.u), Color(0xFF2FBF71))
            T(if (ctl.D("br.ads").b()) "${st.blockedCount} blocked" else "Blocking off", 14, 600, look.tmut)
            if (io.github.lin8x.fluidtv.feature.Tor.on()) { Glyph("onion", Modifier.size(20.u), look.acc); T("Tor", 14, 700, look.acc) }
        }
        Chip("•••", "bmenu") { ctl.push("brmenu") }
    }
}

@Composable
private fun StartPage(st: BrowserState) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val saved = (ctl.D("br.bookmarks") as? JsonArray).orEmpty().map { it.obj()["n"].s() to it.obj()["u"].s() }
    val bms = saved.ifEmpty { listOf("Wikipedia" to "https://en.m.wikipedia.org", "Internet Archive" to "https://archive.org", "OpenStreetMap" to "https://www.openstreetmap.org") }
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    Column(Modifier.fillMaxSize().padding(start = 64.u, top = 120.u, end = 64.u)) {
        T(when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }, 40, 800)
        T((if (ctl.D("br.nav").s() == "Smart focus") "Arrows jump between links and buttons. OK opens. Back goes back. Menu shows or hides this bar." else "Arrows move the pointer. OK clicks. Menu shows or hides this bar.") +
            if (ctl.D("br.priv").b()) " Private by default." else "", 16, 500, look.tmut, lines = 2)
        LazyVerticalGrid(GridCells.Adaptive(200.u), Modifier.padding(top = 26.u), contentPadding = PaddingValues(bottom = 60.u),
            horizontalArrangement = Arrangement.spacedBy(18.u), verticalArrangement = Arrangement.spacedBy(18.u)) {
            itemsIndexed(bms + ("Add" to "")) { k, (n, u) ->
                var f by remember { mutableStateOf(false) }
                Column(Modifier.scale(focusScale(f)).tv("bm$k", {
                    if (u.isEmpty()) ctl.toast("Bookmark a page from the ••• menu while it is open") else { st.url = u; st.bar = true }
                }, onMenu = if (u.isEmpty() || saved.isEmpty()) null else ({
                    ctl.set("D.br.bookmarks", (ctl.D("br.bookmarks") as? JsonArray).orEmpty().filter { it.obj()["u"].s() != u }); ctl.toast("Removed $n")
                }), onFocus = { f = it }).clip(RoundedCornerShape(18.u)).background(if (f) look.sel else look.card).padding(16.u).width(170.u),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.u).clip(RoundedCornerShape(14.u)).background(if (u.isEmpty()) look.card2 else look.acc.copy(alpha = .35f)), contentAlignment = Alignment.Center) {
                        if (u.isEmpty()) Glyph("plus", Modifier.size(28.u)) else T(n.take(1), 26, 800)
                    }
                    T(n, 15, 700, if (f) look.selfg else look.tfg, Modifier.padding(top = 8.u))
                }
            }
        }
    }
}

@Composable
fun BrowserMenu() {
    val ctl = LocalCtl.current
    val st = ctl.browser
    val rows = buildList<Pair<String, () -> Unit>> {
        if (st.url != null) {
            add("Bookmark this page" to { ctl.pop(); ctl.set("D.br.bookmarks", (ctl.D("br.bookmarks") as? JsonArray).orEmpty() + js(mapOf("n" to st.title.take(30).ifEmpty { st.url }, "u" to st.url))); ctl.toast("Bookmarked") })
            add("Add to home screen as a web app" to { ctl.pop(); ctl.addWebApp(st.url!!) })
            if (ctl.D("br.reader").b()) add("Reader view" to {
                ctl.pop(); st.web?.evaluateJavascript(READER_JS) { html ->
                    val h = runCatching { io.github.lin8x.fluidtv.data.JSON.parseToJsonElement(html).let { (it as kotlinx.serialization.json.JsonPrimitive).content } }.getOrNull()
                    if (h != null) st.web?.loadDataWithBaseURL(st.url, h, "text/html", "utf-8", null)
                }
            })
            add("Reload" to { ctl.pop(); st.web?.reload() })
        }
        add("Text size: ${ctl.D("br.zoom").i(125)}%" to { val z = ctl.D("br.zoom").i(125).let { if (it >= 200) 75 else it + 25 }; ctl.set("D.br.zoom", z); st.web?.settings?.textZoom = z })
        add("Private: ${if (ctl.D("br.priv").b()) "on" else "off"}" to { ctl.set("D.br.priv", if (ctl.D("br.priv").b()) 0 else 1) })
        add("Remote control: ${ctl.D("br.nav").s()}" to { ctl.set("D.br.nav", if (ctl.D("br.nav").s() == "Pointer") "Smart focus" else "Pointer") })
        add("Browser settings" to { ctl.clearL(); ctl.openSec("Browser") })
    }
    MenuCard("FluidTV Browser", st.url ?: "Start page", rows)
}
