package io.github.lin8x.fluidtv.feature

import android.os.Build
import android.os.storage.StorageManager
import android.util.Base64
import com.github.luben.zstd.Zstd
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import io.github.lin8x.fluidtv.data.AppState
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumSet
import java.util.Locale
import java.util.TimeZone

/**
 * .fluidbak: "FLUIDBAK", version, flags, key id, optional PIN-wrapped key, then
 * AES-256-GCM(zstd(JSON)) with the header as additional data.
 * The JSON holds the whole FluidTV state (profiles, layouts, settings, PIN hashes) and your own pictures.
 */
object Backup {
    private val MAGIC = "FLUIDBAK".toByteArray()

    class Header(val version: Int, val keyId: String, val pinWrap: String?)

    fun pack(ctl: Ctl): ByteArray {
        val key = Keys.group(ctl.ctx)
        val images = File(ctl.ctx.filesDir, "images").listFiles().orEmpty().filter { it.length() < 3_000_000 }
            .associate { it.name to Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
        val payload = js(mapOf(
            "state" to JSON.encodeToJsonElement(AppState.serializer(), AppState(ctl.profiles.toList(), ctl.d, ctl.onboarded)),
            "images" to images, "made" to System.currentTimeMillis(), "tv" to ctl.D("tvName").s(Build.MODEL),
        )).toString().encodeToByteArray()
        val level = when (ctl.D("bkComp").s()) { "Fast" -> 3; "Balanced" -> 9; else -> 19 }
        val z = Zstd.compress(payload, level)
        val header = ByteArrayOutputStream().also { o ->
            DataOutputStream(o).apply {
                write(MAGIC); writeByte(1)
                val wrap = Keys.pinWrap(ctl)
                writeByte(if (wrap != null) 1 else 0); writeUTF(Keys.id(key)); if (wrap != null) writeUTF(wrap)
            }
        }.toByteArray()
        return header + Crypto.seal(key, z, header)
    }

    fun header(b: ByteArray): Pair<Header, Int> {
        val inp = DataInputStream(b.inputStream())
        val m = ByteArray(8); inp.readFully(m); require(m.contentEquals(MAGIC)) { "Not a FluidTV backup" }
        val v = inp.readUnsignedByte(); val flags = inp.readUnsignedByte(); val id = inp.readUTF()
        val wrap = if (flags and 1 != 0) inp.readUTF() else null
        return Header(v, id, wrap) to (b.size - inp.available())
    }

    /** Opens a backup with this TV's key, or with a PIN or recovery words. */
    fun open(ctl: Ctl, b: ByteArray, pin: String? = null, words: String? = null): Pair<JsonObject, ByteArray> {
        val (h, off) = header(b)
        val candidates = listOfNotNull(
            Keys.group(ctl.ctx).takeIf { Keys.id(it) == h.keyId },
            words?.let { Keys.fromWords(it) },
            if (pin != null && h.pinWrap != null) Keys.unwrapWithPin(h.pinWrap, pin) else null,
        )
        for (k in candidates) {
            val plain = runCatching { Crypto.open(k, b.copyOfRange(off, b.size), b.copyOfRange(0, off)) }.getOrNull() ?: continue
            val json = Zstd.decompress(plain, Zstd.getFrameContentSize(plain).toInt().takeIf { it > 0 } ?: (plain.size * 20))
            return JSON.parseToJsonElement(json.decodeToString()).jsonObject to k
        }
        error(if (h.pinWrap != null) "Wrong PIN or recovery key" else "This backup needs its recovery key")
    }

    fun needsSecret(ctl: Ctl, b: ByteArray): Boolean = runCatching { header(b).first.keyId != Keys.id(Keys.group(ctl.ctx)) }.getOrDefault(true)

    /** Puts a backup's state back, and joins its key so later backups and sync match. */
    fun restore(ctl: Ctl, payload: JsonObject, key: ByteArray) {
        val st = JSON.decodeFromJsonElement(AppState.serializer(), payload["state"]!!)
        val dir = File(ctl.ctx.filesDir, "images").apply { mkdirs() }
        payload["images"]?.jsonObject?.forEach { (n, v) -> runCatching { File(dir, n).writeBytes(Base64.decode(v.jsonPrimitive.content, Base64.NO_WRAP)) } }
        Keys.set(ctl.ctx, key)
        // This TV keeps its own network, storage and Home button setup.
        var d = st.d
        listOf("sec", "via", "vpnSetup", "vpnApp", "vpnPkg", "wgConf", "vm", "killsw", "home", "stRoot", "stTree", "tvName", "tvId", "bootSeen").forEach { k -> ctl.d[k]?.let { d = JsonObject(d + (k to it)) } }
        ctl.profiles.clear(); ctl.profiles.addAll(st.profiles); ctl.d = d; ctl.onboarded = true
        ctl.switchTo(ctl.D("defProf").s("me"))
    }

    fun fileName(): String = "fluidtv-" + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date()) + ".fluidbak"
    fun keepCount(ctl: Ctl) = when (ctl.D("bkKeep").s()) { "Last 5" -> 5; "Forever" -> Int.MAX_VALUE; else -> 30 }
}

/** A place backups (and sync logs) can go. */
interface Dest {
    fun put(name: String, data: ByteArray)
    fun get(name: String): ByteArray
    fun list(): List<Pair<String, Long>>          // name, size (newest first where known)
    fun delete(name: String) {}
    fun test() { list() }
}

object Dests {
    fun of(ctl: Ctl, b: JsonObject): Dest {
        val type = b["type"].s(); val host = b["host"].s(); val port = b["port"].i(0)
        val user = b["user"].s(); val pass = b["pass"].s(); val folder = b["folder"].s().trim('/')
        return when (type) {
            "Fluid server" -> ServerDest(ctl)
            "Folder on this TV" -> FileDest(File(Files.root(ctl), folder.removePrefix(ctl.D("stRoot").s()).trim('/').ifEmpty { ctl.D("stDir.backups").s("Backups") }))
            "USB drive" -> FileDest(File(usbRoot(ctl) ?: error("Plug in a USB drive first"), folder.ifEmpty { "FluidTV/Backups" }))
            "SFTP" -> SftpDest(host, if (port > 0) port else 22, user, pass, b["auth"].s() == "SSH key", "/" + folder)
            "WebDAV" -> DavDest(url(host, port, 443) + "/" + folder, user, pass)
            "Nextcloud" -> DavDest(url(host, port, 443) + "/remote.php/dav/files/${enc(user)}/" + folder, user, pass)
            "SMB (Windows share)" -> SmbDest(host, user, pass, folder)
            "S3-compatible" -> S3Dest(url(host, port, 443), user, pass, folder)
            else -> error("Unknown kind $type")
        }
    }

    private fun url(host: String, port: Int, def: Int): String {
        val h = host.trimEnd('/')
        val base = if (h.startsWith("http")) h else "https://$h"
        return if (port > 0 && port != def && !Regex(":\\d+$").containsMatchIn(base)) "$base:$port" else base
    }

    fun usbRoot(ctl: Ctl): File? = if (Build.VERSION.SDK_INT >= 30)
        ctl.ctx.getSystemService(StorageManager::class.java).storageVolumes.firstOrNull { it.isRemovable }?.directory else null

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

class FileDest(private val dir: File) : Dest {
    override fun put(name: String, data: ByteArray) { dir.mkdirs(); File(dir, name).writeBytes(data) }
    override fun get(name: String) = File(dir, name).readBytes()
    override fun list() = dir.listFiles().orEmpty().filter { it.isFile }.sortedByDescending { it.lastModified() }.map { it.name to it.length() }
    override fun delete(name: String) { File(dir, name).delete() }
    override fun test() { dir.mkdirs(); require(dir.canWrite()) { "Folder is not writable" } }
}

/** Your FluidTV server. */
class ServerDest(private val ctl: Ctl) : Dest {
    private fun req(path: String, method: String = "GET", body: ByteArray? = null): ByteArray {
        val base = ctl.D("server.url").s().trimEnd('/').ifEmpty { error("Connect your FluidTV server first") }
        val c = URL("$base$path").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s())
        if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        if (c.responseCode !in 200..299) error("Server said ${c.responseCode}")
        return c.inputStream.use { it.readBytes() }.also { c.disconnect() }
    }
    override fun put(name: String, data: ByteArray) { req("/api/backups/${Dests.enc(name)}?keep=${Backup.keepCount(ctl)}", "PUT", data) }
    override fun get(name: String) = req("/api/backups/${Dests.enc(name)}")
    override fun list() = JSON.parseToJsonElement(req("/api/backups").decodeToString()).jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content to (it.jsonObject["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L) }
    override fun delete(name: String) { req("/api/backups/${Dests.enc(name)}", "DELETE") }
}

class SftpDest(private val host: String, private val port: Int, private val user: String, private val secret: String, private val key: Boolean, private val dir: String) : Dest {
    private fun <T> session(f: (ChannelSftp) -> T): T {
        val j = JSch()
        if (key) j.addIdentity("fluidtv", secret.toByteArray(), null, null)
        val s = j.getSession(user, host, port)
        if (!key) s.setPassword(secret)
        s.setConfig("StrictHostKeyChecking", "no"); s.connect(10_000)
        try {
            val ch = s.openChannel("sftp") as ChannelSftp; ch.connect(10_000)
            try { return f(ch) } finally { ch.disconnect() }
        } finally { s.disconnect() }
    }
    private fun mk(ch: ChannelSftp) { var p = ""; dir.split('/').filter { it.isNotEmpty() }.forEach { seg -> p += "/$seg"; runCatching { ch.stat(p) }.onFailure { ch.mkdir(p) } } }
    override fun put(name: String, data: ByteArray) = session { mk(it); it.put(data.inputStream(), "$dir/$name") }
    override fun get(name: String) = session { c -> c.get("$dir/$name").use { it.readBytes() } }
    override fun list() = session { c -> mk(c); @Suppress("UNCHECKED_CAST") (c.ls(dir) as java.util.Vector<ChannelSftp.LsEntry>).filter { !it.attrs.isDir }.sortedByDescending { it.attrs.mTime }.map { it.filename to it.attrs.size } }
    override fun delete(name: String) = session { it.rm("$dir/$name") }
}

/** WebDAV and Nextcloud. */
class DavDest(private val base: String, private val user: String, private val pass: String) : Dest {
    private fun call(url: String, method: String, body: ByteArray? = null, depth: String? = null): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        if (method == "PROPFIND" || method == "MKCOL") {
            runCatching { HttpURLConnection::class.java.getDeclaredField("method").apply { isAccessible = true }.set(c, method) }
        } else c.requestMethod = method
        c.connectTimeout = 10_000; c.readTimeout = 60_000
        if (user.isNotEmpty()) c.setRequestProperty("Authorization", "Basic " + Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP))
        depth?.let { c.setRequestProperty("Depth", it) }
        if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        val out = runCatching { (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } }.getOrNull() ?: ByteArray(0)
        c.disconnect(); return code to out
    }
    private fun ensure() { var p = base.substringBefore("/", base); base.removePrefix(p).split('/').filter { it.isNotEmpty() }.forEach { seg -> p += "/$seg"; call("$p/", "MKCOL") } }
    override fun put(name: String, data: ByteArray) { ensure(); val (c, _) = call("${base.trimEnd('/')}/${Dests.enc(name)}", "PUT", data); require(c in 200..299) { "WebDAV said $c" } }
    override fun get(name: String): ByteArray { val (c, b) = call("${base.trimEnd('/')}/${Dests.enc(name)}", "GET"); require(c in 200..299) { "WebDAV said $c" }; return b }
    override fun list(): List<Pair<String, Long>> {
        val (c, b) = call(base.trimEnd('/') + "/", "PROPFIND", null, "1")
        require(c in 200..299) { "WebDAV said $c" }
        val x = b.decodeToString()
        return Regex("<[a-zA-Z]*:?href>([^<]+)</[a-zA-Z]*:?href>").findAll(x).map { java.net.URLDecoder.decode(it.groupValues[1].trimEnd('/').substringAfterLast('/'), "UTF-8") }
            .filter { it.endsWith(".fluidbak") || it.endsWith(".log") }.map { it to 0L }.toList().sortedByDescending { it.first }
    }
    override fun delete(name: String) { call("${base.trimEnd('/')}/${Dests.enc(name)}", "DELETE") }
}

/** Windows shares. Folder is "share/path/inside". */
class SmbDest(private val host: String, private val user: String, private val pass: String, folder: String) : Dest {
    private val share = folder.substringBefore('/'); private val path = folder.substringAfter('/', "").replace('/', '\\')
    private fun <T> disk(f: (DiskShare) -> T): T = SMBClient().use { cl ->
        cl.connect(host).use { con ->
            val dom = user.substringBefore('\\', ""); val u = user.substringAfter('\\')
            val s = con.authenticate(AuthenticationContext(u, pass.toCharArray(), dom))
            (s.connectShare(share) as DiskShare).use { f(it) }
        }
    }
    private fun p(n: String) = if (path.isEmpty()) n else "$path\\$n"
    private fun mk(d: DiskShare) { var acc = ""; path.split('\\').filter { it.isNotEmpty() }.forEach { seg -> acc = if (acc.isEmpty()) seg else "$acc\\$seg"; if (!d.folderExists(acc)) d.mkdir(acc) } }
    override fun put(name: String, data: ByteArray) = disk { d ->
        mk(d)
        d.openFile(p(name), EnumSet.of(AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OVERWRITE_IF, null).use { f -> f.outputStream.use { it.write(data) } }
    }
    override fun get(name: String) = disk { d -> d.openFile(p(name), EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { f -> f.inputStream.use { it.readBytes() } } }
    override fun list() = disk { d -> mk(d); d.list(path).filter { !it.fileName.startsWith(".") && it.endOfFile > 0 }.sortedByDescending { it.changeTime.toEpochMillis() }.map { it.fileName to it.endOfFile } }
    override fun delete(name: String) = disk { it.rm(p(name)) }
}

/** S3-compatible storage (Backblaze B2, Wasabi, MinIO, AWS) with Signature V4, path-style. Folder is "bucket/prefix". */
class S3Dest(private val endpoint: String, private val access: String, private val secret: String, folder: String) : Dest {
    private val bucket = folder.substringBefore('/'); private val prefix = folder.substringAfter('/', "").let { if (it.isEmpty()) "" else "$it/" }
    private val host = URL(endpoint).host
    private val region = Regex("s3[.-]([a-z0-9-]+)\\.").find(host)?.groupValues?.get(1)?.takeIf { it != "amazonaws" } ?: "us-east-1"

    private fun hex(b: ByteArray) = Crypto.hex(b)
    private fun call(method: String, key: String, query: String = "", body: ByteArray = ByteArray(0)): Pair<Int, ByteArray> {
        val now = Date()
        val amz = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(now); val day = amz.take(8)
        val path = "/" + bucket + (if (key.isEmpty()) "/" else "/" + key.split('/').joinToString("/") { Dests.enc(it) })
        val ph = hex(Crypto.sha256(body))
        val canon = "$method\n$path\n$query\nhost:$host\nx-amz-content-sha256:$ph\nx-amz-date:$amz\n\nhost;x-amz-content-sha256;x-amz-date\n$ph"
        val scope = "$day/$region/s3/aws4_request"
        val sts = "AWS4-HMAC-SHA256\n$amz\n$scope\n" + hex(Crypto.sha256(canon.toByteArray()))
        var k = Crypto.hmac("AWS4$secret".toByteArray(), day.toByteArray())
        k = Crypto.hmac(k, region.toByteArray()); k = Crypto.hmac(k, "s3".toByteArray()); k = Crypto.hmac(k, "aws4_request".toByteArray())
        val sig = hex(Crypto.hmac(k, sts.toByteArray()))
        val c = URL(endpoint.trimEnd('/') + path + (if (query.isNotEmpty()) "?$query" else "")).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 10_000; c.readTimeout = 60_000
        c.setRequestProperty("x-amz-date", amz); c.setRequestProperty("x-amz-content-sha256", ph)
        c.setRequestProperty("Authorization", "AWS4-HMAC-SHA256 Credential=$access/$scope, SignedHeaders=host;x-amz-content-sha256;x-amz-date, Signature=$sig")
        if (method == "PUT") { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        val out = runCatching { (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } }.getOrNull() ?: ByteArray(0)
        c.disconnect(); return code to out
    }
    override fun put(name: String, data: ByteArray) { val (c, b) = call("PUT", prefix + name, body = data); require(c in 200..299) { "S3 said $c ${b.decodeToString().take(120)}" } }
    override fun get(name: String): ByteArray { val (c, b) = call("GET", prefix + name); require(c in 200..299) { "S3 said $c" }; return b }
    override fun list(): List<Pair<String, Long>> {
        val q = "list-type=2" + if (prefix.isNotEmpty()) "&prefix=" + Dests.enc(prefix) else ""
        val (c, b) = call("GET", "", q); require(c in 200..299) { "S3 said $c ${b.decodeToString().take(120)}" }
        val x = b.decodeToString()
        return Regex("<Key>([^<]+)</Key>.*?<Size>(\\d+)</Size>", RegexOption.DOT_MATCHES_ALL).findAll(x)
            .map { it.groupValues[1].removePrefix(prefix) to it.groupValues[2].toLong() }.toList().sortedByDescending { it.first }
    }
    override fun delete(name: String) { call("DELETE", prefix + name) }
}

/** Places in the device state (D.bks). */
fun Ctl.bkPlaces(): List<JsonObject> = (D("bks") as? JsonArray).orEmpty().map { it.obj() }
fun Ctl.setBkPlaces(l: List<JsonObject>) = set("D.bks", l)
fun Ctl.updateBkPlace(i: Int, f: (JsonObject) -> JsonObject) = setBkPlaces(bkPlaces().mapIndexed { k, p -> if (k == i) f(p) else p })
fun JsonObject.put(k: String, v: Any?) = JsonObject(this + (k to js(v)))
