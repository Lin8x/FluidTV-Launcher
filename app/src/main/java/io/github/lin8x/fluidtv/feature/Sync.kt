package io.github.lin8x.fluidtv.feature

import android.os.Build
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lin8x.fluidtv.BuildConfig
import io.github.lin8x.fluidtv.data.AppState
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.BackupFormat
import io.github.lin8x.fluidtv.data.Cipher
import io.github.lin8x.fluidtv.data.EncMode
import io.github.lin8x.fluidtv.data.SyncLogic
import io.github.lin8x.fluidtv.data.SyncRules
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.at
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Keeps several TVs in step. Every change is one small entry: which profile, which setting path,
 * the new value and when. Each TV writes its own log, encrypted with the group key; TVs never
 * overwrite each other's files. Newest change wins (or this TV wins), and every applied change
 * remembers the old value so Sync history can undo it on all TVs.
 */
object Sync {
    data class Tv(val id: String, val name: String, val model: String, val version: String, val last: Long, val own: List<String>, val me: Boolean)

    val tvs = mutableStateListOf<Tv>()
    var lastSync by mutableStateOf(0L)
    var status by mutableStateOf("")
    private var applying = false
    private val clock = SyncLogic.Clock()
    private fun pendingList(ctl: Ctl): List<JsonObject> = (ctl.D("syncPending") as? JsonArray).orEmpty().map { it.obj() }
    private fun quietSet(ctl: Ctl, k: String, v: JsonElement) { val a = applying; applying = true; ctl.d = JsonObject(ctl.d + (k to v)); applying = a }
    private fun writer(ctl: Ctl, p: String, k: String): SyncLogic.Stamp? = SyncLogic.Stamp.parse(ctl.D("syncKeys").obj()["$p\u0001$k"].s())
    private fun setWriter(ctl: Ctl, p: String, k: String, st: SyncLogic.Stamp) = quietSet(ctl, "syncKeys", JsonObject(ctl.D("syncKeys").obj() + ("$p\u0001$k" to js(st.toString()))))
    private var job: Job? = null

    /** Never leaves this TV when "Each TV keeps its own network, display and sound" is on. */
    private val LOCAL = listOf("sec", "via", "vpn", "wgConf", "vm", "killsw", "home", "homePaused", "obState", "permAsked", "stRoot", "stDir", "stTree", "tvName", "tvId", "tvOwn",
        "bootSeen", "wrong", "ob", "server", "syncPending", "syncKeys", "syncClock", "argon", "syncHist", "syncSeq", "adbLater", "obState", "syncTs", "pc", "geoCity", "lat", "lon", "bkLast", "bks")

    private fun category(p: String, k: String): String = when {
        p == "P" || k.startsWith("pin") || k.startsWith("lock") || k.startsWith("decoy") || k in setOf("showPicker", "defProf", "guestHidden", "autoWipe") -> "Profiles, PINs and locks"
        k.startsWith("cats") || k.startsWith("pins") || k.startsWith("hidden") || k.startsWith("ov") || k == "webapps" || k == "photos" || k == "auto" -> "Apps, favourites and order"
        k.startsWith("wd") || k in setOf("wOrder", "wPos", "wArea") -> "Widgets"
        k.startsWith("bg") || k.startsWith("ss.b") -> "Wallpapers"
        k == "recent" -> "Continue watching"
        k in setOf("mode", "theme", "acc", "hero", "shape", "size", "radius", "corner", "names", "icon", "rowt", "preset", "fx", "anim", "openAnim") || k.startsWith("e") || k.startsWith("pb") || k.startsWith("accT") -> "Layout and look"
        else -> "Other settings"
    }

    private fun wanted(ctl: Ctl, p: String, k: String): Boolean {
        val mode = ctl.D("syncMode").s()
        if (mode == "Off") return false
        if (k in setOf("seeded", "known")) return false
        if (p == "D" && ctl.D("syncLocal").b() && LOCAL.any { k == it || k.startsWith("$it.") }) return false
        if (p == "D" && ctl.D("tvOwnKeys").strs().any { k.startsWith(it) }) return false
        return mode == "Everything" || ctl.D("syncWhat").obj()[category(p, k)].b()
    }

    fun install(ctl: Ctl) {
        if (ctl.D("tvId").s().isEmpty()) ctl.d = JsonObject(ctl.d + ("tvId" to js(Crypto.hex(Crypto.random(8)))))
        if (ctl.D("tvName").s().isEmpty()) ctl.d = JsonObject(ctl.d + ("tvName" to js(Build.MODEL)))
        clock.see(ctl.D("syncClock").l(0))
        ctl.changeHooks += { p, k, v ->
            if (!applying && wanted(ctl, p, k)) {
                val old = if (p == "D") ctl.D(k) else null
                val me = ctl.D("tvId").s(); val ts = clock.tick(System.currentTimeMillis())
                val e = JSON.parseToJsonElement(js(mapOf("tv" to me, "ts" to ts, "p" to p, "k" to k, "v" to v)).toString()).jsonObject
                // Kept on disk until the server or backup place has it, so a restart loses nothing.
                quietSet(ctl, "syncPending", JsonArray(pendingList(ctl) + e))
                quietSet(ctl, "syncClock", js(ts))
                setWriter(ctl, p, k, SyncLogic.Stamp(ts, me))
                addHistory(ctl, e, old, local = true)
                kick.trySend(Unit)
            }
        }
        job?.cancel()
        job = ctl.scope.launch {
            // Live: changes go out as soon as they're made (pusher), and other TVs' changes arrive
            // through one long-polling request held open by the server (puller): no constant polling.
            launch {
                for (k in kick) {
                    delay(400) // a burst of changes goes out together
                    if (ctl.D("syncMode").s() != "Off" && every(ctl) == SyncRules.LIVE) runCatching { push(ctl) }
                }
            }
            var fails = 0; var n = 0; var lastPlaces = 0L
            while (isActive) {
                if (ctl.D("syncMode").s() == "Off") { delay(30_000); continue }
                val ms = every(ctl)
                val ok = when (ms) {
                    SyncRules.MANUAL -> { delay(30_000); true }
                    SyncRules.LIVE -> {
                        // Backup places don't long-poll: check them every 2 minutes alongside.
                        val places = System.currentTimeMillis() - lastPlaces > 120_000
                        if (places) lastPlaces = System.currentTimeMillis()
                        runCatching { now(ctl, quiet = true, waitS = 50, places = places) }.isSuccess
                    }
                    else -> { delay(ms); runCatching { now(ctl, quiet = true) }.isSuccess }
                }
                fails = if (ok) 0 else fails + 1
                if (!ok) delay(SyncRules.backoff(fails))
                if (++n % 20 == 0) runCatching { refreshTvs(ctl) }
            }
        }
    }

    private val kick = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    private val pushLock = kotlinx.coroutines.sync.Mutex()

    /** The chosen interval, clamped for how this TV syncs. */
    fun every(ctl: Ctl): Long = SyncRules.every(ctl.D("syncEvery").s("Live"), useServer(ctl))

    private fun addHistory(ctl: Ctl, e: JsonObject, old: JsonElement?, local: Boolean) {
        val h = (ctl.D("syncHist") as? JsonArray).orEmpty().toMutableList()
        h.add(0, JsonObject(e + mapOf("old" to (old ?: JsonNull), "local" to js(local))))
        applying = true
        ctl.d = JsonObject(ctl.d + ("syncHist" to JsonArray(h.take(100))))
        applying = false
    }

    // ---------------------------------------------------------------- transport

    private fun gid(ctl: Ctl) = Keys.id(Keys.group(ctl.ctx))

    private fun http(ctl: Ctl, path: String, method: String = "GET", body: String? = null, readMs: Int = 15_000): String {
        val base = ctl.D("server.url").s().trimEnd('/').ifEmpty { error("No server") }
        val c = Link.open(ctl, "$base$path")
        c.requestMethod = method; c.connectTimeout = 5000; c.readTimeout = readMs
        c.setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s())
        c.setRequestProperty("Content-Type", "application/json")
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        if (c.responseCode !in 200..299) error("Server said ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    private fun seal(ctl: Ctl, e: JsonObject) = BackupFormat.sealEntry(Keys.mode(ctl), Keys.group(ctl.ctx), e.toString().toByteArray())
    private fun unseal(ctl: Ctl, b: String): JsonObject? = runCatching {
        JSON.parseToJsonElement(BackupFormat.openEntry(Keys.group(ctl.ctx), b).decodeToString()).jsonObject
    }.getOrNull()

    private fun useServer(ctl: Ctl) = ctl.D("server.url").s().isNotEmpty() && ctl.D("syncVia").s() != "Backup places only"
    private fun usePlaces(ctl: Ctl) = ctl.D("syncVia").s() != "Server only" && ctl.bkPlaces().any { it["on"].b() && it["type"].s() != "Fluid server" }

    /** Sends this TV's queued changes (kept on disk until they arrive, so going offline loses nothing). */
    suspend fun push(ctl: Ctl) = pushLock.withLock {
        val out = pendingList(ctl)
        if (out.isEmpty()) return@withLock
        val tv = ctl.D("tvId").s()
        withContext(Dispatchers.IO) {
            if (useServer(ctl)) http(ctl, "/api/sync/${gid(ctl)}/log", "POST", js(mapOf("tv" to tv, "blobs" to out.map { seal(ctl, it) })).toString())
            if (usePlaces(ctl)) {
                val dest = Dests.of(ctl, ctl.bkPlaces().first { it["on"].b() && it["type"].s() != "Fluid server" })
                val name = "sync-$tv.log"
                val prev = runCatching { dest.get(name).decodeToString() }.getOrDefault("")
                dest.put(name, (prev + out.joinToString("") { seal(ctl, it) + "\n" }).toByteArray())
            }
        }
        // Everything we sent arrived: drop exactly those from the queue (new ones may have come in meanwhile).
        val sent = out.map { it["ts"].l() to it["k"].s() }.toSet()
        quietSet(ctl, "syncPending", JsonArray(pendingList(ctl).filter { (it["ts"].l() to it["k"].s()) !in sent }))
    }

    /** Push our changes, pull everyone else's. [waitS] > 0 holds the request until a change comes (live). */
    suspend fun now(ctl: Ctl, quiet: Boolean = false, waitS: Int = 0, places: Boolean = true) {
        push(ctl)
        val tv = ctl.D("tvId").s()
        val got = withContext(Dispatchers.IO) {
            val incoming = mutableListOf<JsonObject>()
            if (useServer(ctl)) {
                val g = gid(ctl)
                http(ctl, "/api/sync/$g/tv", "POST", js(mapOf("id" to tv, "name" to ctl.D("tvName").s(), "model" to Build.MODEL, "version" to BuildConfig.VERSION_NAME,
                    "own" to ctl.D("tvOwn").strs())).toString())
                val after = ctl.D("syncSeq").l(0)
                val r = JSON.parseToJsonElement(http(ctl, "/api/sync/$g/log?after=$after&not=$tv" + if (waitS > 0) "&wait=$waitS" else "", readMs = (waitS + 15) * 1000)).jsonObject
                r["entries"]?.jsonArray?.forEach { x -> unseal(ctl, x.jsonObject["blob"]!!.jsonPrimitive.content)?.let { incoming += it } }
                r["seq"]?.jsonPrimitive?.content?.toLongOrNull()?.let { s -> withContext(Dispatchers.Main) { applying = true; ctl.d = JsonObject(ctl.d + ("syncSeq" to js(s))); applying = false } }
            }
            if (places && usePlaces(ctl)) {
                val dest = Dests.of(ctl, ctl.bkPlaces().first { it["on"].b() && it["type"].s() != "Fluid server" })
                val name = "sync-$tv.log"
                dest.list().map { it.first }.filter { it.startsWith("sync-") && it != name }.forEach { f ->
                    val seen = ctl.D("syncTs.$f").l(0)
                    val lines = runCatching { dest.get(f).decodeToString().lines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
                    lines.drop(seen.toInt()).forEach { l -> unseal(ctl, l)?.let { incoming += it } }
                    withContext(Dispatchers.Main) { applying = true; ctl.d = JsonObject(ctl.d + ("syncTs" to JsonObject(ctl.D("syncTs").obj() + (f to js(lines.size))))); applying = false }
                }
            }
            incoming
        }
        got.sortedBy { it["ts"].l() }.forEach { apply(ctl, it) }
        lastSync = System.currentTimeMillis()
        if (!quiet) ctl.toast("Synced" + if (got.isNotEmpty()) " · ${got.size} changes from your other TVs" else "")
    }

    private fun apply(ctl: Ctl, e: JsonObject) {
        val p = e["p"].s(); val k = e["k"].s(); val v = e["v"] ?: JsonNull; val ts = e["ts"].l()
        if (!wanted(ctl, p, k)) return
        val stamp = SyncLogic.Stamp(ts, e["tv"].s())
        clock.see(ts); quietSet(ctl, "syncClock", js(clock.last))
        if (!SyncLogic.shouldApply(stamp, writer(ctl, p, k), ctl.D("tvId").s(), ctl.D("syncConf").s() == "This TV wins")) return
        setWriter(ctl, p, k, stamp)
        val old = if (p == "D") ctl.D(k) else ctl.profiles.firstOrNull { it.id == p }?.s?.let { s -> if (k.contains('\u0000')) null else s.at(k) }
        applying = true
        runCatching {
            when {
                p == "D" -> ctl.d = ctl.d.with(k, v)
                p == "P" -> (v as? JsonObject)?.get("n")?.jsonPrimitive?.content?.let { n -> ctl.setProfile(k) { it.copy(n = n) } }
                k.contains('\u0000') -> { val ix = ctl.profiles.indexOfFirst { it.id == p }; if (ix >= 0) ctl.profiles[ix] = ctl.profiles[ix].copy(s = ctl.profiles[ix].s.with(k.split('\u0000'), if (v is JsonNull) null else v)) }
                k == "preset" -> ctl.applyPreset(v.jsonPrimitive.content, p)
                else -> { val ix = ctl.profiles.indexOfFirst { it.id == p }; if (ix >= 0) ctl.profiles[ix] = ctl.profiles[ix].copy(s = ctl.profiles[ix].s.with(k, v)) }
            }
        }
        applying = false
        addHistory(ctl, e, old, local = false)
    }

    /** Undo one history entry everywhere: set the old value again (it syncs like any change). */
    fun undo(ctl: Ctl, ix: Int) {
        val h = (ctl.D("syncHist") as? JsonArray).orEmpty().getOrNull(ix)?.obj() ?: return
        val p = h["p"].s(); val k = h["k"].s(); val old = h["old"] ?: JsonNull
        if (old is JsonNull && p != "D") { ctl.toast("This change can't be undone from here"); return }
        when (p) {
            "D" -> ctl.set("D.$k", old)
            "P" -> {}
            else -> if (p == ctl.pid) ctl.set(k, old) else ctl.setIn(p, k, old)
        }
        ctl.toast("Undone on all TVs")
    }

    suspend fun refreshTvs(ctl: Ctl) {
        val me = ctl.D("tvId").s()
        val list = withContext(Dispatchers.IO) {
            if (!useServer(ctl)) return@withContext null
            JSON.parseToJsonElement(http(ctl, "/api/sync/${gid(ctl)}/tvs")).jsonArray.map { it.jsonObject }.map { o ->
                Tv(o["id"].s(), o["name"].s(), o["model"].s(), o["version"].s(), o["last"].l(), o["own"].strs(), o["id"].s() == me)
            }
        } ?: listOf(Tv(me, ctl.D("tvName").s(), Build.MODEL, BuildConfig.VERSION_NAME, System.currentTimeMillis(), ctl.D("tvOwn").strs(), true))
        tvs.clear(); tvs.addAll(list.sortedByDescending { it.me })
    }

    suspend fun removeTv(ctl: Ctl, id: String) = withContext(Dispatchers.IO) { http(ctl, "/api/sync/${gid(ctl)}/tv/$id", "DELETE") }

    // ---------------------------------------------------------------- joining

    private fun ticket(words: String) = Crypto.hex(Crypto.sha256(("fluidtv-join:" + words.trim().lowercase()).toByteArray())).take(32)
    private fun wrapKey(words: String) = Crypto.pbkdf2(words.trim().lowercase(), "fluidtv-join".toByteArray(), 200_000)

    private fun body(ctl: Ctl) = js(mapOf("key" to Crypto.b64(Keys.group(ctl.ctx)), "token" to ctl.D("server.token").s(),
        "snap" to JSON.encodeToString(AppState.serializer(), AppState(ctl.profiles.toList(), ctl.d, true)))).toString()

    /**
     * On the TV you already have: six words, and a one-time ticket on the server for 10 minutes.
     * Standard: the ticket holds the setup sealed with a key from the words.
     * Strong: the new TV sends its hybrid public key first (X25519 + ML-KEM-768); the setup is then
     * sealed to that key and to the words, so it stays safe even if the words were overheard.
     */
    suspend fun invite(ctl: Ctl): String = withContext(Dispatchers.IO) {
        val words = (1..6).map { Crypto.WORDS[Crypto.random(1)[0].toInt() and 0xFF] }.joinToString(" ")
        val t = ticket(words); val wk = wrapKey(words)
        if (Keys.mode(ctl) != EncMode.STRONG) {
            http(ctl, "/api/join/$t", "PUT", js(mapOf("v" to 1, "blob" to Crypto.b64(Crypto.seal(wk, body(ctl).toByteArray())))).toString())
        } else {
            http(ctl, "/api/join/$t", "PUT", js(mapOf("v" to 2)).toString())
            ctl.scope.launch(Dispatchers.IO) {
                val until = System.currentTimeMillis() + 10 * 60_000
                while (System.currentTimeMillis() < until) {
                    delay(2000)
                    val req = runCatching { JSON.parseToJsonElement(http(ctl, "/api/join/${t}r")).jsonObject }.getOrNull() ?: continue
                    val pub = runCatching { Cipher.sivOpen(wk, Cipher.unb64(req["pub"].s())) }.getOrNull() ?: continue
                    val (ct, ss) = Cipher.hybridEncap(pub)
                    val box = Cipher.sivSeal(Cipher.hkdf(ss + wk, "fluidtv-join-v2"), body(ctl).toByteArray())
                    http(ctl, "/api/join/${t}k", "PUT", js(mapOf("ct" to Cipher.b64(ct), "box" to Cipher.b64(box))).toString())
                    break
                }
            }
        }
        words
    }

    /** On the new TV: the six words fetch the group key and a copy of the other TV's setup. */
    suspend fun join(ctl: Ctl, words: String) {
        val r = withContext(Dispatchers.IO) {
            if (ctl.D("server.url").s().isEmpty()) ServerFinder.find(ctl.ctx)?.let { u -> withContext(Dispatchers.Main) { ctl.d = ctl.d.with("server.url", js(u)) } }
            val t = ticket(words); val wk = wrapKey(words)
            val j = JSON.parseToJsonElement(http(ctl, "/api/join/$t")).jsonObject
            if (j["v"].s("1") != "2") return@withContext JSON.parseToJsonElement(Crypto.open(wk, Crypto.unb64(j["blob"].s())).decodeToString()).jsonObject
            val me = Keys.device(ctl.ctx)
            http(ctl, "/api/join/${t}r", "PUT", js(mapOf("pub" to Cipher.b64(Cipher.sivSeal(wk, me.pub)))).toString())
            repeat(90) {
                delay(2000)
                val k = runCatching { JSON.parseToJsonElement(http(ctl, "/api/join/${t}k")).jsonObject }.getOrNull() ?: return@repeat
                val ss = Cipher.hybridDecap(me, Cipher.unb64(k["ct"].s()))
                return@withContext JSON.parseToJsonElement(Cipher.sivOpen(Cipher.hkdf(ss + wk, "fluidtv-join-v2"), Cipher.unb64(k["box"].s())).decodeToString()).jsonObject
            }
            error("The other TV did not answer. Keep Add another TV open on it and try again.")
        }
        Keys.set(ctl.ctx, Crypto.unb64(r["key"].s()))
        val st = JSON.decodeFromString(AppState.serializer(), r["snap"].s())
        val keep = listOf("tvId", "tvName", "sec", "via", "home", "homePaused", "stRoot", "stDir", "server")
        var d = st.d; keep.forEach { k -> ctl.d[k]?.let { d = JsonObject(d + (k to it)) } }
        d = JsonObject(d + ("server" to JsonObject(ctl.D("server").obj() + ("token" to js(r["token"].s())))))
        ctl.profiles.clear(); ctl.profiles.addAll(st.profiles)
        ctl.d = JsonObject(d + mapOf("syncSeq" to js(0), "syncPending" to JsonArray(emptyList()), "syncKeys" to JsonObject(emptyMap()))); ctl.onboarded = true
        ctl.switchTo(ctl.D("defProf").s("me"))
    }
}
