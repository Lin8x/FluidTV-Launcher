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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import io.github.lin8x.fluidtv.data.BrowserNav
import io.github.lin8x.fluidtv.data.JSON
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.booleanOrNull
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
import kotlinx.coroutines.launch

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


/** One browser tab: what it shows and where you were (scroll and the focused element). */
class BrowserTab(url: String?) {
    var url by mutableStateOf(url)
    var title by mutableStateOf("")
    var scrollY = 0
    var focus = -1
}

class BrowserState {
    val tabs = mutableStateListOf(BrowserTab(null))
    var cur by mutableIntStateOf(0)
    val tab get() = tabs[cur.coerceIn(0, tabs.lastIndex)]
    var url: String?
        get() = tab.url
        set(v) { tab.url = v }
    var title: String
        get() = tab.title
        set(v) { tab.title = v }
    var blockedCount by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    /** The toolbar, opened with Up at the top of the page; it takes the arrows while open. */
    var bar by mutableStateOf(false)
    /** The toolbar shown because the pointer reached the top edge (the pointer clicks it). */
    var peek by mutableStateOf(false)
    /** "Links" or "Pointer". */
    var mode by mutableStateOf("Links")
    var modeInit = false
    /** The pointer, in pixels from the browser's top-left corner. */
    var cx by mutableStateOf(640f); var cy by mutableStateOf(360f)
    var web: WebView? = null
    /** Toolbar buttons' places on screen, for pointer clicks. */
    val barRects = mutableMapOf<String, Rect>()
    val barActions = mutableMapOf<String, () -> Unit>()
    var okDownAt = 0L; var holdFired = false; var lastMove = 0L; var speed = 1f
    /** Page loading, 0-100 (the bar under the top edge). */
    var progress by mutableIntStateOf(100)
    /** When a link was pressed (for the debug timing log). */
    var tapAt = 0L
    /** One-time keys for pages handing FluidTV the bytes of a blob: download. */
    val blobKeys = mutableSetOf<String>()
    /** Scroll and focus to put back once a tab's page has loaded again. */
    var restore: BrowserTab? = null

    fun open(u: String) { url = u; web?.loadUrl(u) }
}

private const val READER_JS = """(function(){var a=document.querySelector('article')||document.querySelector('main')||document.body;var t=document.title;
var ps=[].slice.call(a.querySelectorAll('h1,h2,h3,p,li,blockquote')).map(function(e){return '<'+e.tagName.toLowerCase()+'>'+e.innerText.replace(/</g,'&lt;')+'</'+e.tagName.toLowerCase()+'>'}).join('');
return '<html><head><meta name=viewport content="width=device-width"><style>body{font:26px/1.6 sans-serif;max-width:900px;margin:40px auto;background:#101318;color:#eef1f8;padding:0 30px}h1,h2,h3{line-height:1.2}</style></head><body><h1>'+t+'</h1>'+ps+'</body></html>'})()"""

/**
 * Link mode, inside the page: keeps the list of what can be focused (links, buttons, text boxes…),
 * draws the accent ring, scrolls, clicks and types. Where to move is decided in Kotlin (BrowserNav),
 * so it's tested. Installed once per page; every call checks it's there.
 *
 * Kept cheap for 1-2 GB boxes: the element list is cached and only rebuilt after the page changes
 * (a MutationObserver just marks it stale), only elements within a screen or so of the view are
 * measured and sent, and visibility uses checkVisibility() instead of getComputedStyle() on every
 * element. OK clicks the focused element directly, without a scan.
 */
private const val NAV_JS = """window.__ftv=window.__ftv||(function(){var els=[],cur=null,dirty=true,ring=null,acc='#5ef1ff',
SEL='a[href],button,input:not([type=hidden]),textarea,select,summary,[role=button],[role=link],[role=tab],[role=menuitem],[role=checkbox],[tabindex]:not([tabindex="-1"]),[onclick],[contenteditable=true]';
try{new MutationObserver(function(){dirty=true}).observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['hidden','disabled','href','tabindex']})}catch(x){}
function bx(e){var rs=e.getClientRects();return rs.length>1?rs[0]:e.getBoundingClientRect()}
function ok(e){if(e.checkVisibility)return e.checkVisibility({visibilityProperty:true,opacityProperty:true});return e.offsetParent!==null}
function list(){if(dirty||(cur&&!document.contains(cur))){els=[].slice.call(document.querySelectorAll(SEL));dirty=false}return els}
function scan(){var E=list(),H=innerHeight,out=[];for(var i=0;i<E.length;i++){var e=E[i],r=bx(e);if(r.width<2||r.height<2||r.bottom<-H||r.top>2*H||!ok(e))continue;out.push([i,r.left,r.top,r.width,r.height])}
return JSON.stringify({w:innerWidth,h:H,sy:scrollY,cur:cur?E.indexOf(cur):-1,b:out})}
function place(){if(!ring){ring=document.createElement('div');ring.style.cssText='position:fixed;pointer-events:none;z-index:2147483647;border:4px solid '+acc+';border-radius:8px;box-shadow:0 0 0 8px '+acc+'44;transition:left .12s,top .12s,width .12s,height .12s';document.documentElement.appendChild(ring)}
if(!cur||!document.contains(cur)){ring.style.display='none';return}var r=bx(cur);ring.style.display='block';ring.style.left=(r.left-6)+'px';ring.style.top=(r.top-6)+'px';ring.style.width=(r.width+12)+'px';ring.style.height=(r.height+12)+'px'}
addEventListener('scroll',place,{passive:true});addEventListener('resize',place);
function isInput(e){var t=(e.tagName||'').toLowerCase(),y=(e.type||'').toLowerCase();return t=='textarea'||e.isContentEditable||(t=='input'&&['text','search','email','url','tel','password','number',''].indexOf(y)>=0)}
return{scan:scan,
focus:function(i){var e=list()[i];if(!e)return -1;cur=e;var r=e.getBoundingClientRect();if(r.top<70||r.bottom>innerHeight-70)e.scrollIntoView({block:'center'});try{e.focus({preventScroll:true})}catch(x){}place();return i},
step:function(d){var E=list(),i=cur?E.indexOf(cur):-1;for(var k=0;k<E.length;k++){i=(i+d+E.length)%E.length;var r=E[i].getBoundingClientRect();if(r.width>=2&&r.height>=2&&ok(E[i]))return this.focus(i)}return -1},
hide:function(){if(ring)ring.style.display='none'},show:place,
has:function(){return !!(cur&&document.contains(cur))},
click:function(){var e=cur;if(!e||!document.contains(e))return '{"none":true}';
if(isInput(e))return JSON.stringify({input:true,v:e.value||'',pw:(e.type||'')=='password',ph:e.placeholder||e.getAttribute('aria-label')||''});
e.click();return '{}'},
type:function(v,go){var e=cur;if(!e)return;e.focus();var d=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e),'value');if(d&&d.set)d.set.call(e,v);else e.value=v;
e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));
if(go){var k={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true};e.dispatchEvent(new KeyboardEvent('keydown',k));e.dispatchEvent(new KeyboardEvent('keypress',k));e.dispatchEvent(new KeyboardEvent('keyup',k));if(e.form){if(e.form.requestSubmit)e.form.requestSubmit();else e.form.submit()}}},
scroll:function(dx,dy){scrollBy({left:dx*innerWidth*.6,top:dy*innerHeight*.6,behavior:'smooth'})},
to:function(y){scrollTo(0,y)},acc:function(c){acc=c;if(ring){ring.style.borderColor=c;ring.style.boxShadow='0 0 0 8px '+c+'44'}},
name:function(u){var a=document.querySelector('a[href="'+u.replace(/"/g,'\\"')+'"]');return a&&a.getAttribute('download')||''}}})();"""

/** What the page sends back from a scan: [ids] are indexes in its element list, [boxes] their places. */
private class Scan(val w: Float, val h: Float, val sy: Int, val cur: Int, val ids: List<Int>, val boxes: List<BrowserNav.Box>) {
    val curPos get() = ids.indexOf(cur)
}

private fun parseScan(raw: String?): Scan? = runCatching {
    val inner = JSON.parseToJsonElement(raw ?: return null).jsonPrimitive.content
    val o = JSON.parseToJsonElement(inner).jsonObject
    val rows = o["b"]!!.jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.floatOrNull ?: 0f } }
    Scan(o["w"]!!.jsonPrimitive.floatOrNull ?: 1f, o["h"]!!.jsonPrimitive.floatOrNull ?: 1f, o["sy"]!!.jsonPrimitive.intOrNull ?: 0,
        o["cur"]!!.jsonPrimitive.intOrNull ?: -1, rows.map { it[0].toInt() }, rows.map { v -> BrowserNav.Box(v[1], v[2], v[3], v[4]) })
}.getOrNull()

private fun WebView.nav(code: String, cb: ((String?) -> Unit)? = null) = evaluateJavascript("$NAV_JS;$code") { cb?.invoke(it) }

/** Link mode: the arrow [dir] from the focused element (or the first one on screen). */
private fun linkMove(st: BrowserState, dir: BrowserNav.Dir, onTop: () -> Unit) {
    val w = st.web ?: return
    w.nav("__ftv.scan()") { raw ->
        val sc = parseScan(raw) ?: return@nav
        val from = sc.curPos
        val n = if (from < 0) BrowserNav.nearest(0f, 0f, sc.boxes, sc.h) else BrowserNav.pick(sc.boxes[from], sc.boxes, dir, from)
        if (n >= 0) { w.nav("__ftv.focus(${sc.ids[n]})"); return@nav }
        // Nothing further that way: scroll, or at the top of the page, open the toolbar.
        when (dir) {
            BrowserNav.Dir.UP -> if (sc.sy <= 0) onTop() else w.nav("__ftv.scroll(0,-1)")
            BrowserNav.Dir.DOWN -> w.nav("__ftv.scroll(0,1)")
            BrowserNav.Dir.LEFT -> w.nav("__ftv.scroll(-1,0)")
            BrowserNav.Dir.RIGHT -> w.nav("__ftv.scroll(1,0)")
        }
    }
}

/** Tab and Shift+Tab: the next or previous element in page order. */
private fun linkStep(st: BrowserState, back: Boolean) { st.web?.nav("__ftv.step(${if (back) -1 else 1})") }

/** OK in link mode: clicks the focused element straight away, or for a text box, types on the TV keyboard and sends it. */
private fun linkClick(ctl: Ctl, st: BrowserState) {
    val w = st.web ?: return
    st.tapAt = SystemClock.uptimeMillis()
    w.nav("__ftv.click()") { res ->
        val o = runCatching { JSON.parseToJsonElement(JSON.parseToJsonElement(res ?: "\"{}\"").jsonPrimitive.content).jsonObject }.getOrNull() ?: return@nav
        when {
            o["none"] != null -> linkMove(st, BrowserNav.Dir.DOWN) {} // nothing focused yet: focus the first element
            o["input"]?.jsonPrimitive?.booleanOrNull == true -> ctl.push("kb", "t" to (o["ph"]?.jsonPrimitive?.content?.ifBlank { null } ?: "Type here"),
                "v" to (o["v"]?.jsonPrimitive?.content ?: ""), "mask" to (o["pw"]?.jsonPrimitive?.booleanOrNull == true), "ok" to "Go",
                "cb" to { v: String -> w.nav("__ftv.type(${js(v)}, true)") })
        }
    }
}

/** Switches between links and the pointer, keeping your place (the nearest element / its centre). */
private fun toggleMode(ctl: Ctl, st: BrowserState) {
    val w = st.web
    val toPointer = st.mode == "Links"
    st.mode = if (toPointer) "Pointer" else "Links"
    ctl.toast(if (toPointer) "➤ Pointer: arrows move the pointer" else "◎ Links: arrows jump between links")
    w ?: return
    w.nav("__ftv.scan()") { raw ->
        val sc = parseScan(raw) ?: return@nav
        val k = if (sc.w > 0) w.width / sc.w else 1f // page pixels → screen pixels
        if (toPointer) {
            sc.boxes.getOrNull(sc.curPos)?.let { b -> st.cx = b.cx * k; st.cy = b.cy * k }
            w.nav("__ftv.hide()")
        } else {
            st.peek = false
            val n = BrowserNav.nearest(st.cx / k, st.cy / k, sc.boxes, sc.h)
            if (n >= 0) w.nav("__ftv.focus(${sc.ids[n]})") else w.nav("__ftv.show()")
        }
    }
}

/**
 * A download from the page. Ordinary addresses go to FluidTV's downloader (same connection, cookies
 * and user agent as the page). A data: address is decoded here; a blob: one only exists inside the
 * page, so the page reads it and hands the bytes over once, with a one-time key.
 */
private fun download(ctl: Ctl, st: BrowserState, w: WebView, url: String, ua: String?, cd: String?, mime: String?) {
    when {
        url.startsWith("data:") -> {
            val head = url.substringBefore(','); val body = url.substringAfter(',', "")
            val bytes = runCatching { if (head.endsWith(";base64")) android.util.Base64.decode(body, android.util.Base64.DEFAULT) else java.net.URLDecoder.decode(body, "UTF-8").toByteArray() }.getOrNull()
            if (bytes == null) { ctl.toast("Couldn't read that download"); return }
            io.github.lin8x.fluidtv.feature.Downloads.saveBytes(ctl, io.github.lin8x.fluidtv.feature.Downloads.nameFor("file", cd, head.removePrefix("data:").substringBefore(';')), bytes)
        }
        url.startsWith("blob:") -> {
            val key = java.util.UUID.randomUUID().toString(); st.blobKeys += key
            val fallback = io.github.lin8x.fluidtv.feature.Downloads.nameFor("download", cd, mime)
            w.nav("(function(){var n=__ftv.name(${js(url)})||${js(fallback)};fetch(${js(url)}).then(function(r){return r.blob()}).then(function(b){" +
                "if(b.size>64*1024*1024){FtvDl.fail(${js(key)},'it is bigger than 64 MB');return}var f=new FileReader();f.onload=function(){FtvDl.save(${js(key)},n,f.result)};f.readAsDataURL(b)})" +
                ".catch(function(e){FtvDl.fail(${js(key)},String(e))})})()")
        }
        url.startsWith("http://") || url.startsWith("https://") -> io.github.lin8x.fluidtv.feature.Downloads.start(ctl, url, ua, cd, mime, st.url)
        else -> ctl.toast("FluidTV can't download that kind of address")
    }
}

/** What a page can call for a blob: download: only with the one-time key FluidTV just gave it. */
private class BlobBridge(val ctl: Ctl, val st: BrowserState) {
    @android.webkit.JavascriptInterface fun save(key: String, name: String, dataUrl: String) {
        if (!st.blobKeys.remove(key)) return
        val bytes = runCatching { android.util.Base64.decode(dataUrl.substringAfter(','), android.util.Base64.DEFAULT) }.getOrNull() ?: return
        ctl.scope.launch { io.github.lin8x.fluidtv.feature.Downloads.saveBytes(ctl, name, bytes) }
    }
    @android.webkit.JavascriptInterface fun fail(key: String, why: String) {
        if (!st.blobKeys.remove(key)) return
        ctl.scope.launch { ctl.toast("Couldn't download it: $why") }
    }
}

/** Debug builds: how long one link scan takes on the current page, the old way and the new way. */
fun browserBench(ctl: Ctl) {
    val w = ctl.browser.web ?: return
    val js = "(function(){var S='a[href],button,input:not([type=hidden]),textarea,select,summary,[role=button],[role=link],[role=tab],[role=menuitem],[role=checkbox],[tabindex]:not([tabindex=\\\"-1\\\"]),[onclick],[contenteditable=true]';" +
        "var t0=performance.now();var E=[].slice.call(document.querySelectorAll(S)).filter(function(e){var r=e.getBoundingClientRect();if(r.width<2||r.height<2)return false;var s=getComputedStyle(e);return s.visibility!='hidden'&&s.display!='none'&&s.opacity!='0'});" +
        "var j=JSON.stringify(E.map(function(e){var r=e.getBoundingClientRect();return [r.left,r.top,r.width,r.height]}));var old=performance.now()-t0;" +
        "var t1=performance.now();var a=__ftv.scan();var first=performance.now()-t1;var t2=performance.now();__ftv.scan();var again=performance.now()-t2;" +
        "return 'elements '+document.querySelectorAll(S).length+', old scan '+old.toFixed(1)+' ms ('+j.length+' bytes), new scan '+first.toFixed(1)+' ms ('+a.length+' bytes), again '+again.toFixed(1)+' ms'})()"
    w.nav(js) { r -> android.util.Log.d("FtvBrowser", "bench ${w.url}: $r") }
}

private fun hexOf(c: Color) = "#%06X".format(0xFFFFFF and android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()))

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val st = ctl.browser
    if (!st.modeInit) { st.modeInit = true; st.mode = BrowserNav.mode(ctl.D("br.nav").s()) }
    ctl.browserUrl?.let { u -> ctl.browserUrl = null; if (u.isNotEmpty() && st.web != null) st.open(u) else st.url = u.ifEmpty { null } }
    val priv = ctl.D("br.priv").b() || ctl.bool("incog")
    val dens = LocalDensity.current
    val barPx = with(dens) { 96.u.toPx() }
    val fr = remember { FocusRequester() }
    val barFr = remember { FocusRequester() }
    fun closeBar() { st.bar = false; runCatching { fr.requestFocus() } }
    fun openBar() { st.bar = true; ctl.later(50) { runCatching { barFr.requestFocus() } } }
    SideEffect {
        ctl.screenBack = {
            val w = st.web
            when {
                ctl.scr != "browser" -> false
                st.bar -> { closeBar(); true }
                st.mode == "Pointer" && st.url != null -> { toggleMode(ctl, st); true }
                w != null && st.url != null && w.canGoBack() -> { w.goBack(); true }
                st.url != null -> { st.url = null; true }
                else -> false
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (priv || ctl.bool("clearExit")) { st.web?.clearHistory(); st.web?.clearCache(true); CookieManager.getInstance().removeAllCookies(null); android.webkit.WebStorage.getInstance().deleteAllData() }
            st.web?.destroy(); st.web = null; st.bar = false; st.peek = false
        }
    }
    Box(Modifier.fillMaxSize().background(look.tbg)) {
        val url = st.url
        if (url == null) {
            Column(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                if (e.nativeKeyEvent.keyCode != AKey.KEYCODE_MENU) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyUp) openTabs(ctl, st); true
            }) { BrowserBar(st, barFr, onClose = {}, full = false); StartPage(st) }
        } else {
            val accHex = hexOf(look.acc)
            AndroidView(factory = { c ->
                WebView(c).apply {
                    st.web = this
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = !priv; settings.mediaPlaybackRequiresUserGesture = false
                    settings.textZoom = ctl.D("br.zoom").i(125); settings.loadWithOverviewMode = true; settings.useWideViewPort = true
                    settings.cacheMode = if (priv) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                    settings.setSupportMultipleWindows(false)
                    CookieManager.getInstance().setAcceptCookie(!priv)
                    isFocusable = true; isFocusableInTouchMode = true
                    // Read once: this runs on WebView's network threads for every request, so it must not
                    // touch FluidTV's settings (Compose state) or the screen from there.
                    val blockAds = ctl.D("br.ads").b() || ctl.bool("ads")
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        override fun onProgressChanged(v: WebView, p: Int) { st.progress = p }
                    }
                    setDownloadListener { dl, ua, cd, mime, _ -> download(ctl, st, this, dl, ua, cd, mime) }
                    addJavascriptInterface(BlobBridge(ctl, st), "FtvDl")
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                            if (blockAds && blocked(r.url.host)) { v.post { st.blockedCount++ }; return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) }
                            return null
                        }
                        override fun onPageStarted(v: WebView, u: String?, f: Bitmap?) {
                            st.loading = true; st.progress = 5
                            if (io.github.lin8x.fluidtv.BuildConfig.DEBUG && st.tapAt > 0) android.util.Log.d("FtvBrowser", "link pressed → page started: ${SystemClock.uptimeMillis() - st.tapAt} ms ($u)")
                        }
                        // A page that runs out of memory must not take the launcher down with it.
                        override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                            (v.parent as? android.view.ViewGroup)?.removeView(v); v.destroy()
                            if (st.web === v) st.web = null
                            st.url = null; ctl.toast("That page used too much memory and was closed")
                            return true
                        }
                        override fun onPageFinished(v: WebView, u: String?) {
                            if (io.github.lin8x.fluidtv.BuildConfig.DEBUG && st.tapAt > 0) { android.util.Log.d("FtvBrowser", "link pressed → page finished: ${SystemClock.uptimeMillis() - st.tapAt} ms"); st.tapAt = 0 }
                            st.loading = false; st.progress = 100; st.title = v.title ?: ""; if (u != null && !u.startsWith("data:")) st.url = u
                            v.nav("__ftv.acc('$accHex')")
                            // Back on a tab you'd left: where you were.
                            st.restore?.takeIf { it === st.tab }?.let { t -> st.restore = null; v.nav("__ftv.to(${t.scrollY});__ftv.scan();" + if (t.focus >= 0 && st.mode == "Links") "__ftv.focus(${t.focus})" else "") }
                        }
                    }
                    loadUrl(url)
                }
            }, modifier = Modifier.fillMaxSize().focusRequester(fr).focusable()
                .onPreviewKeyEvent { e -> browserKey(ctl, st, e, barPx, ::openBar) })
            androidx.compose.runtime.LaunchedEffect(url) { runCatching { fr.requestFocus() } }
            if (st.bar || st.peek) BrowserBar(st, barFr, onClose = ::closeBar, full = true)
            if (st.progress < 100) Box(Modifier.fillMaxWidth().height(4.u).background(look.card)) {
                Box(Modifier.fillMaxWidth(st.progress / 100f).height(4.u).background(look.acc))
            }
            ModeSwitch(st)
            HintPill(st)
            if (st.mode == "Pointer") PointerArrow(st) // above the toolbar, which it can click
        }
    }
}

/** Every key while a page is showing (not the toolbar, which takes its own). */
private fun browserKey(ctl: Ctl, st: BrowserState, e: androidx.compose.ui.input.key.KeyEvent, barPx: Float, openBar: () -> Unit): Boolean {
    val ne = e.nativeKeyEvent; val code = ne.keyCode; val down = e.type == KeyEventType.KeyDown
    when (code) {
        AKey.KEYCODE_MENU -> { if (!down) openTabs(ctl, st); return true }
        AKey.KEYCODE_MEDIA_PLAY_PAUSE, AKey.KEYCODE_MEDIA_PLAY, AKey.KEYCODE_MEDIA_PAUSE -> { if (!down) toggleMode(ctl, st); return true }
        AKey.KEYCODE_TAB -> { if (down) { if (st.mode == "Pointer") toggleMode(ctl, st); linkStep(st, ne.isShiftPressed) }; return true }
        AKey.KEYCODE_DPAD_CENTER, AKey.KEYCODE_ENTER, AKey.KEYCODE_NUMPAD_ENTER -> {
            // Hold OK (half a second) switches modes; a short press clicks.
            if (down) {
                if (ne.repeatCount == 0) { st.okDownAt = ne.eventTime; st.holdFired = false }
                else if (!st.holdFired && (ne.isLongPress || ne.eventTime - st.okDownAt >= 500)) { st.holdFired = true; toggleMode(ctl, st) }
            } else if (!st.holdFired) {
                if (st.mode == "Links") linkClick(ctl, st) else pointerClick(st)
            }
            return true
        }
    }
    val dir = when (code) {
        AKey.KEYCODE_DPAD_UP -> BrowserNav.Dir.UP; AKey.KEYCODE_DPAD_DOWN -> BrowserNav.Dir.DOWN
        AKey.KEYCODE_DPAD_LEFT -> BrowserNav.Dir.LEFT; AKey.KEYCODE_DPAD_RIGHT -> BrowserNav.Dir.RIGHT
        else -> return false
    }
    if (!down) return true
    if (st.mode == "Links") { linkMove(st, dir, openBar); return true }
    pointerMove(st, dir, ne.eventTime, barPx)
    return true
}

/** Pointer mode: moves faster while held; the side and bottom edges scroll, the top edge shows the toolbar. */
private fun pointerMove(st: BrowserState, dir: BrowserNav.Dir, t: Long, barPx: Float) {
    val w = st.web ?: return
    st.speed = if (t - st.lastMove < 180) minOf(st.speed + .5f, 6f) else 1f
    st.lastMove = t
    val step = 22f * st.speed * (w.resources.displayMetrics.density / 2f).coerceAtLeast(.75f)
    val wd = w.width.toFloat(); val ht = w.height.toFloat()
    when (dir) {
        BrowserNav.Dir.LEFT -> if (st.cx <= 8f) w.nav("__ftv.scroll(-1,0)") else st.cx = (st.cx - step).coerceAtLeast(4f)
        BrowserNav.Dir.RIGHT -> if (st.cx >= wd - 8f) w.nav("__ftv.scroll(1,0)") else st.cx = (st.cx + step).coerceAtMost(wd - 4f)
        BrowserNav.Dir.DOWN -> if (st.cy >= ht - 12f) w.nav("__ftv.scroll(0,1)") else st.cy = (st.cy + step).coerceAtMost(ht - 4f)
        BrowserNav.Dir.UP -> st.cy = (st.cy - step).coerceAtLeast(4f)
    }
    // The toolbar shows while the pointer is in the top strip, so the pointer can click it.
    st.peek = st.cy < barPx
    if (dir == BrowserNav.Dir.UP && st.cy <= 4f) w.nav("__ftv.scroll(0,-1)")
}

/** OK with the pointer: a toolbar button if it's over one, otherwise a tap on the page. */
private fun pointerClick(st: BrowserState) {
    if (st.peek) {
        st.barRects.entries.firstOrNull { (_, r) -> st.cx >= r.left - 6 && st.cx <= r.right + 6 && st.cy >= r.top - 6 && st.cy <= r.bottom + 6 }
            ?.let { (k, _) -> st.barActions[k]?.invoke(); return }
        return
    }
    val w = st.web ?: return
    val t = SystemClock.uptimeMillis(); st.tapAt = t
    w.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, st.cx, st.cy, 0))
    w.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, st.cx, st.cy, 0))
}

private fun openTabs(ctl: Ctl, st: BrowserState) {
    val w = st.web
    if (w == null) { ctl.push("brtabs"); return }
    w.nav("__ftv.scan()") { raw -> parseScan(raw)?.let { st.tab.scrollY = it.sy; st.tab.focus = it.cur }; ctl.push("brtabs") }
}

@Composable
private fun PointerArrow(st: BrowserState) {
    val dens = LocalDensity.current
    val x = with(dens) { st.cx.toDp() }; val y = with(dens) { st.cy.toDp() }
    androidx.compose.foundation.Canvas(Modifier.offset(x, y).size(30.u)) {
        val s = size.width / 24f
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(4 * s, 2 * s); lineTo(20 * s, 11 * s); lineTo(13 * s, 13 * s); lineTo(10 * s, 20 * s); close() }
        drawPath(p, Color.White)
        drawPath(p, Color.Black, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * s))
    }
}

/** The corner switch: which mode you're in, and how to change it. */
@Composable
private fun ModeSwitch(st: BrowserState) {
    val look = LocalLook.current
    Box(Modifier.fillMaxSize().padding(end = 24.u, bottom = 84.u), contentAlignment = Alignment.BottomEnd) {
        Row(Modifier.clip(CircleShape).background(Color(0xEE0B0E16)).padding(5.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.u)) {
            listOf("Links" to "◎ Links", "Pointer" to "➤ Pointer").forEach { (k, t) ->
                val on = st.mode == k
                T(t, 15, 700, if (on) Color(0xFF07090F) else look.tmut, Modifier.clip(CircleShape).background(if (on) look.acc else Color.Transparent).padding(horizontal = 14.u, vertical = 6.u))
            }
            T("hold OK or ⏯ to switch", 13, 600, look.tmut, Modifier.padding(start = 4.u, end = 10.u))
        }
    }
}

/** The keys for what's on screen now. */
@Composable
private fun HintPill(st: BrowserState) {
    val look = LocalLook.current
    val keys = when {
        st.bar -> listOf("← →" to "pick", "OK" to "use", "Down / Back" to "back to the page")
        st.mode == "Links" -> listOf("Arrows" to "jump between links", "OK" to "open", "Up at the top" to "toolbar", "Menu" to "tabs", "Hold OK" to "pointer")
        else -> listOf("Arrows" to "move the pointer", "OK" to "click", "Top edge" to "toolbar", "Other edges" to "scroll", "Back" to "links")
    }
    Box(Modifier.fillMaxSize().padding(bottom = 18.u), contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.clip(CircleShape).background(Color(0xE80B0E16)).padding(horizontal = 18.u, vertical = 9.u), horizontalArrangement = Arrangement.spacedBy(18.u)) {
            keys.forEach { (k, v) -> Row(horizontalArrangement = Arrangement.spacedBy(5.u)) { T(k, 14, 800, look.acc); T(v, 14, 500, look.tfg) } }
        }
    }
}

private fun Float.dp_() = androidx.compose.ui.unit.Dp(this)

/** The toolbar: back, forward, reload, address, text size, bookmark, pointer, tabs, more. */
@Composable
private fun BrowserBar(st: BrowserState, barFr: FocusRequester, onClose: () -> Unit, full: Boolean) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val w = st.web
    fun address() = ctl.push("kb", "t" to "Search ${ctl.D("br.engine").s()} or type a web address", "v" to "", "url" to true, "cb" to { q: String ->
        val t = q.trim(); if (t.isNotEmpty()) { onClose(); st.open(if (Regex("^[\\w-]+(\\.[\\w-]+)+(/.*)?$").matches(t) || t.startsWith("http")) (if (t.startsWith("http")) t else "https://$t") else searchUrl(ctl, t)) }
    })
    val items = buildList<Triple<String, String, () -> Unit>> {
        if (full) {
            add(Triple("back", "←") { if (w?.canGoBack() == true) w.goBack() else st.url = null })
            add(Triple("fwd", "→") { if (w?.canGoForward() == true) w.goForward() else ctl.toast("Nothing to go forward to") })
            add(Triple("reload", "⟳") { w?.reload() })
        }
        add(Triple("addr", "") { address() })
        if (full) {
            add(Triple("zoom", "A−A+") { val z = ctl.D("br.zoom").i(125).let { if (it >= 200) 75 else it + 25 }; ctl.set("D.br.zoom", z); w?.settings?.textZoom = z; ctl.toast("Text size: $z%") })
            add(Triple("star", "☆") { ctl.set("D.br.bookmarks", (ctl.D("br.bookmarks") as? JsonArray).orEmpty() + js(mapOf("n" to st.title.take(30).ifEmpty { st.url }, "u" to st.url))); ctl.toast("Bookmarked") })
            add(Triple("ptr", if (st.mode == "Pointer") "◎ Links" else "➤ Pointer") { onClose(); toggleMode(ctl, st) })
        }
        val dls = io.github.lin8x.fluidtv.feature.Downloads.list(ctl)
        val run = dls.count { it.status == "running" }
        add(Triple("dl", if (run > 0) "↓$run" else if (dls.isEmpty()) "⬇" else "⬇ ${dls.size}") { onClose(); ctl.push("brdl") })
        add(Triple("tabs", "${st.tabs.size} tab" + if (st.tabs.size == 1) "" else "s") { onClose(); openTabs(ctl, st) })
        add(Triple("more", "•••") { ctl.push("brmenu") })
    }
    st.barActions.clear(); items.forEach { (k, _, a) -> st.barActions[k] = a }
    Row(Modifier.fillMaxWidth().background(look.tbg).padding(horizontal = 24.u, vertical = 18.u)
        .onPreviewKeyEvent { e ->
            if (!full || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.nativeKeyEvent.keyCode) { AKey.KEYCODE_DPAD_DOWN -> { onClose(); true }; AKey.KEYCODE_DPAD_UP -> true; else -> false }
        },
        horizontalArrangement = Arrangement.spacedBy(10.u), verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { i, (k, label, a) ->
            var f by remember { mutableStateOf(false) }
            val hot = f || (st.peek && st.barRects[k]?.let { r -> st.cx >= r.left - 6 && st.cx <= r.right + 6 && st.cy >= r.top - 6 && st.cy <= r.bottom + 6 } == true)
            val m = Modifier.then(if (i == 0) Modifier.focusRequester(barFr) else Modifier)
                .tv("bar_$k", a, def = !full && k == "addr", onFocus = { f = it })
                .onGloballyPositioned { st.barRects[k] = it.boundsInRoot() }
                .height(52.u).clip(RoundedCornerShape(14.u)).background(if (hot) look.sel else look.card).padding(horizontal = 16.u)
            if (k == "addr") Row(m.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
                Glyph("search", Modifier.size(20.u), if (hot) look.selfg else look.tmut)
                T(st.url?.let { st.title.ifEmpty { it } } ?: "Search ${ctl.D("br.engine").s()} or type a web address", 16, 600, if (hot) look.selfg else look.tmut)
                Spacer(Modifier.weight(1f))
                if (st.url != null) T(if (ctl.D("br.ads").b()) "${st.blockedCount} blocked" else "", 13, 600, if (hot) look.selfg else look.tmut)
            } else Box(m, contentAlignment = Alignment.Center) { T(label, 17, 800, if (hot) look.selfg else look.tfg) }
        }
    }
}

/** Menu: every tab as a card. OK opens one, Menu closes one (never the last), + New tab. */
@Composable
fun BrowserTabs() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val st = ctl.browser
    fun go(i: Int) {
        ctl.pop()
        if (i == st.cur) return
        st.cur = i
        val t = st.tab
        st.restore = t
        if (t.url != null) st.web?.loadUrl(t.url!!) ?: run { st.url = t.url }
    }
    CardBox("Tabs", "OK opens a tab · Menu closes one · Back returns", 1180) {
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.padding(horizontal = 16.u).height(420.u), horizontalArrangement = Arrangement.spacedBy(18.u), verticalArrangement = Arrangement.spacedBy(18.u)) {
            itemsIndexed(st.tabs + null) { i, t ->
                var f by remember { mutableStateOf(false) }
                Column(Modifier.scale(focusScale(f)).tv("tab$i", {
                    if (t == null) { st.tabs.add(BrowserTab(null)); ctl.pop(); st.cur = st.tabs.lastIndex; ctl.toast("New tab") } else go(i)
                }, onMenu = if (t == null || st.tabs.size < 2) null else ({
                    st.tabs.removeAt(i); if (st.cur >= st.tabs.size || st.cur > i) st.cur = (st.cur - 1).coerceAtLeast(0)
                    ctl.toast("Closed ${t.title.ifEmpty { t.url ?: "the tab" }.take(40)}")
                    st.restore = st.tab; st.tab.url?.let { u -> st.web?.loadUrl(u) }
                }), def = i == st.cur, onFocus = { f = it }).clip(RoundedCornerShape(18.u)).background(if (f) look.sel else if (t == null) look.acc.copy(alpha = .12f) else look.card).height(200.u)) {
                    if (t == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("＋ New tab", 20, 800, if (f) look.selfg else look.acc) }
                    else {
                        Box(Modifier.fillMaxWidth().height(120.u).background(look.acc.copy(alpha = .18f)), contentAlignment = Alignment.Center) { T((t.title.ifEmpty { t.url ?: "Start page" }).take(1).uppercase(), 40, 800) }
                        T(t.title.ifEmpty { t.url?.let { u -> android.net.Uri.parse(u).host } ?: "Start page" } + if (i == st.cur) " · open now" else "", 16, 700, if (f) look.selfg else look.tfg, Modifier.padding(start = 14.u, top = 10.u), lines = 1)
                        T(t.url?.let { u -> android.net.Uri.parse(u).host } ?: "Type an address", 13, 500, if (f) look.selfg else look.tmut, Modifier.padding(start = 14.u), lines = 1)
                    }
                }
            }
        }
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
        T("Arrows jump between links and buttons, OK opens. Hold OK or press ⏯ for a pointer. Up at the top: toolbar. Menu: tabs." +
            if (ctl.D("br.priv").b()) " Private by default." else "", 16, 500, look.tmut, lines = 2)
        LazyVerticalGrid(GridCells.Adaptive(200.u), Modifier.padding(top = 26.u), contentPadding = PaddingValues(bottom = 60.u),
            horizontalArrangement = Arrangement.spacedBy(18.u), verticalArrangement = Arrangement.spacedBy(18.u)) {
            itemsIndexed(bms + ("Add" to "")) { k, (n, u) ->
                var f by remember { mutableStateOf(false) }
                Column(Modifier.scale(focusScale(f)).tv("bm$k", {
                    if (u.isEmpty()) ctl.toast("Bookmark a page with ☆ in the toolbar while it's open") else st.open(u)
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
            add("Add to home screen as a web app" to { ctl.pop(); ctl.addWebApp(st.url!!) })
            if (ctl.D("br.reader").b()) add("Reader view" to {
                ctl.pop(); st.web?.evaluateJavascript(READER_JS) { html ->
                    val h = runCatching { io.github.lin8x.fluidtv.data.JSON.parseToJsonElement(html).let { (it as kotlinx.serialization.json.JsonPrimitive).content } }.getOrNull()
                    if (h != null) st.web?.loadDataWithBaseURL(st.url, h, "text/html", "utf-8", null)
                }
            })
        }
        add("Private: ${if (ctl.D("br.priv").b()) "on" else "off"}" to { ctl.set("D.br.priv", if (ctl.D("br.priv").b()) 0 else 1) })
        add("Start in: ${BrowserNav.mode(ctl.D("br.nav").s())}" to { ctl.set("D.br.nav", if (BrowserNav.mode(ctl.D("br.nav").s()) == "Pointer") "Links" else "Pointer") })
        add("Browser settings" to { ctl.clearL(); ctl.openSec("Browser") })
    }
    MenuCard("FluidTV Browser", st.url ?: "Start page", rows)
}
