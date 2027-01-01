package io.github.lin8x.fluidtv.ui

import android.content.Intent
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Files
import io.github.lin8x.fluidtv.feature.requestPerm
import java.io.File

/** File kinds: glyph, dark, light colour, label (mockup FK). */
val FK = mapOf(
    "image" to listOf("image", 0xFF0D3A5C, 0xFF2FA6E8, "Photo"), "video" to listOf("film", 0xFF2B1650, 0xFF8C4DFF, "Video"),
    "audio" to listOf("note", 0xFF4A1D0F, 0xFFF2763A, "Music"), "doc" to listOf("doc", 0xFF4A3A0F, 0xFFD9B42B, "Document"),
    "dir" to listOf("folder", 0xFF2A3242, 0xFF6B7891, "Folder"), "apk" to listOf("android", 0xFF173A2A, 0xFF36B37E, "App installer"),
    "bak" to listOf("shield", 0xFF16245E, 0xFF3F6CFF, "Backup"),
)

fun kindOf(f: File): String = when {
    f.isDirectory -> "dir"
    else -> when (f.extension.lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" -> "image"; "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts" -> "video"
        "mp3", "m4a", "aac", "flac", "ogg", "wav", "opus" -> "audio"; "apk" -> "apk"; "fluidbak" -> "bak"; else -> "doc"
    }
}

fun fmtSize(b: Long): String = when { b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9); b >= 1_000_000 -> "${b / 1_000_000} MB"; b >= 1000 -> "${b / 1000} KB"; else -> "$b B" }
fun fBytes(f: File): Long = if (f.isDirectory) (f.listFiles()?.sumOf { fBytes(it) } ?: 0L) else f.length()
fun fWhen(f: File): String = ago(f.lastModified())

class FilesState {
    var path by mutableStateOf<List<File>>(emptyList())
    var sel by mutableStateOf<Set<File>?>(null)
    var clip by mutableStateOf<Pair<String, List<File>>?>(null)
    var sort by mutableStateOf("Name")
    var view by mutableStateOf("Grid")
    var gen by mutableStateOf(0)
    /** The file to focus when the folder opens (Show in Files from the browser's downloads). */
    var pick by mutableStateOf<File?>(null)
    /** Files in Downloads changed after this get the "New" badge (when you last looked before now). */
    var newSince by mutableStateOf(Long.MAX_VALUE)
}

fun Ctl.fs(): FilesState = filesState

/** Places on the left: the FluidTV folder, its folders, and any USB drives. */
fun Ctl.places(): List<Triple<String, File, String>> {
    val root = Files.root(this)
    val out = mutableListOf(Triple("All files", root, "home"))
    listOf("fromPc" to "folder", "toPc" to "folder", "downloads" to "updown", "phone" to "phone", "shots" to "image", "backups" to "shield").forEach { (id, g) ->
        out += Triple(D("stDir.$id").s(id), Files.dir(this, id), g)
    }
    val sm = ctx.getSystemService(StorageManager::class.java)
    if (Build.VERSION.SDK_INT >= 30) sm.storageVolumes.filter { it.isRemovable }.forEach { v -> v.directory?.let { out += Triple(v.getDescription(ctx), it, "box") } }
    return out
}

@Composable
fun FilesScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val st = ctl.fs()
    val root = Files.root(ctl)
    if (st.path.isEmpty()) st.path = listOf(root)
    ctl.filesOpen?.let { st.path = listOf(root, it); ctl.filesOpen = null }
    val dir = st.path.last()
    SideEffect { ctl.screenBack = { filesBack(ctl) } }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (ctl.D("share").s() != "Off" && ctl.D("server.url").s().isNotEmpty()) {
            val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { io.github.lin8x.fluidtv.feature.Share.once(ctl) }.getOrDefault(0) }
            if (n > 0) { st.gen++; ctl.toast("$n files synced with your PC") }
        }
    }
    val dlDir = Files.dir(ctl, "downloads")
    androidx.compose.runtime.LaunchedEffect(dir) {
        if (dir == dlDir) { st.newSince = ctl.D("dlSeen").l(0); ctl.set("D.dlSeen", System.currentTimeMillis()) }
    }
    val canRead = root.exists() || root.mkdirs()
    val items = remember(dir, st.sort, st.gen) {
        if (dir == root) ctl.places()   // makes sure the place folders exist before listing
        val l = dir.listFiles()?.filter { !it.name.startsWith(".") && !it.name.endsWith(".part") }.orEmpty()
        val by: Comparator<File> = when (st.sort) {
            "Newest" -> compareByDescending { it.lastModified() }; "Size" -> compareByDescending { fBytes(it) }
            "Type" -> compareBy<File> { kindOf(it) }.thenBy { it.name.lowercase() }; else -> compareBy { it.name.lowercase() }
        }
        l.sortedWith(compareBy<File> { !it.isDirectory }.then(by))
    }
    val crumbs = listOf(ctl.D("stRoot").s()) + st.path.drop(1).map { it.name }
    Box(Modifier.fillMaxSize()) {
        Header("Files", crumbs.joinToString("  ›  "))
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.u, end = 52.u)) { TopWidgets() }
        // places
        LazyColumn(Modifier.padding(start = 40.u, top = 130.u).width(280.u).fillMaxHeight().focusGroup(), contentPadding = PaddingValues(bottom = 120.u)) {
            itemsIndexed(ctl.places()) { k, (n, f, g) ->
                SRow("fp$k", n, glyph = g, def = false, onClick = { st.path = if (f == root) listOf(root) else listOf(root, f); st.sel = null; st.pick = null; st.gen++ },
                    right = { T("${f.list()?.count { !it.startsWith(".") && !it.endsWith(".part") } ?: 0}", 14, 600, LocalFg.current.copy(alpha = .7f)) })
            }
            item {
                val sf = runCatching { StatFs(root.path) }.getOrNull()
                if (sf != null) Column(Modifier.padding(16.u)) {
                    T("${fmtSize(sf.totalBytes - sf.availableBytes)} used · ${fmtSize(sf.availableBytes)} free", 13, 600, look.tmut)
                    Box(Modifier.padding(vertical = 6.u).fillMaxWidth().height(6.u).clip(CircleShape).background(look.card2)) {
                        Box(Modifier.fillMaxWidth(1f - sf.availableBytes.toFloat() / sf.totalBytes).height(6.u).background(look.bar))
                    }
                    T(when (ctl.D("share").s()) { "Off" -> "Sync is off"; else -> if (ctl.D("server.url").s().isEmpty()) "No server connected" else "Syncs with your FluidTV server" }, 13, 600, look.tmut)
                }
            }
        }
        Column(Modifier.padding(start = 340.u, top = 120.u)) {
            Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
                val sel = st.sel; val clip = st.clip
                when {
                    sel != null -> {
                        T("${sel.size} selected", 16, 700, modifier = Modifier.padding(top = 8.u, end = 6.u))
                        Chip("Select all", "ftAll") { st.sel = items.toSet() }
                        Chip("Copy", "ftCopy") { if (sel.isEmpty()) ctl.toast("Tick some files first") else { st.clip = "copy" to sel.toList(); st.sel = null; ctl.toast("Open the folder you want, then choose Copy here") } }
                        Chip("Move", "ftMove") { if (sel.isEmpty()) ctl.toast("Tick some files first") else { st.clip = "cut" to sel.toList(); st.sel = null; ctl.toast("Open the folder you want, then choose Move here") } }
                        Chip("Delete", "ftDel") { ctl.fDelete(sel.toList()) }
                        Chip("Done", "ftDone") { st.sel = null }
                    }
                    clip != null -> {
                        Chip("${if (clip.first == "cut") "Move" else "Copy"} ${clip.second.size} here", "ftPaste", hi = true, def = true) { ctl.fPaste(dir) }
                        Chip("Cancel", "ftCancel") { st.clip = null }
                    }
                    else -> {
                        Chip("New folder", "ftNew", def = items.isEmpty()) {
                            ctl.push("kb", "t" to "New folder name", "v" to "", "cb" to { v: String ->
                                val f = uniq(dir, v.trim().ifEmpty { "New folder" }); if (f.mkdirs()) { st.gen++; ctl.toast("Made ${f.name}") } else ctl.toast("Could not make the folder here")
                            })
                        }
                        Chip("Select", "ftSel") { st.sel = emptySet(); ctl.toast("OK ticks files. Then choose Copy, Move or Delete") }
                        Chip("Sort: ${st.sort}", "ftSort") { val o = listOf("Name", "Newest", "Size", "Type"); st.sort = o[(o.indexOf(st.sort) + 1) % o.size] }
                        Chip("View: ${st.view}", "ftView") { st.view = if (st.view == "Grid") "List" else "Grid" }
                    }
                }
            }
            if (!canRead || (dir == root && root.list() == null)) {
                Column(Modifier.padding(top = 40.u)) {
                    T("FluidTV can't open ${ctl.D("stRoot").s()} yet", 22, 700)
                    T("Allow \"Photos, videos and files\" so FluidTV can keep your files in one folder you can open from any file manager.", 16, 500, look.tmut, lines = 2)
                    Btn("Allow access", "fAllow", def = true) { ctl.requestPerm("files") { st.gen++ } }
                }
            } else if (items.isEmpty()) Column(Modifier.padding(top = 50.u)) {
                Glyph("folder", Modifier.size(60.u), look.tmut); T("This folder is empty", 22, 700)
                T(if (st.clip != null) "Choose ${if (st.clip!!.first == "cut") "Move" else "Copy"} here above." else "Send files from your PC or phone, or make a new folder.", 16, 500, look.tmut)
            } else if (st.view == "Grid") {
                LazyVerticalGrid(GridCells.Adaptive(190.u), Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.u, end = 52.u, bottom = 120.u),
                    horizontalArrangement = Arrangement.spacedBy(18.u), verticalArrangement = Arrangement.spacedBy(22.u)) {
                    itemsIndexed(items, key = { _, f -> f.path }) { k, f -> FileCard(f, if (st.pick != null && st.pick in items) f == st.pick else k == 0) }
                }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 20.u, end = 52.u, bottom = 120.u)) {
                itemsIndexed(items, key = { _, f -> f.path }) { k, f -> FileRow(f, if (st.pick != null && st.pick in items) f == st.pick else k == 0) }
            }
        }
        Hint("OK" to if (st.sel != null) "select" else "open", "Menu" to "copy, move, rename, delete", "Back" to if (st.sel != null) "stop selecting" else if (st.path.size > 1) "up a folder" else "home",
            modifier = Modifier.align(Alignment.BottomStart))
    }
}

private fun uniq(dir: File, name: String): File {
    var f = File(dir, name); var i = 2
    val base = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || !name.contains('.')) "" else ".$it" }
    while (f.exists()) { f = File(dir, "$base ($i)$ext"); i++ }
    return f
}

private fun filesBack(ctl: Ctl): Boolean {
    if (ctl.scr != "shared") return false
    val st = ctl.fs()
    if (st.sel != null) { st.sel = null; return true }
    if (st.path.size > 1) { st.path = st.path.dropLast(1); st.pick = null; return true }
    if (st.clip != null) { st.clip = null; return true }
    return false
}

fun Ctl.fOpen(f: File) {
    val st = fs()
    st.sel?.let { s -> st.sel = if (f in s) s - f else s + f; return }
    when (kindOf(f)) {
        "dir" -> { st.path = st.path + f; st.gen++ }
        "image" -> push("photo", "src" to f.absolutePath)
        "bak" -> (acts["bkrestorefile"] ?: { _ -> toast("Restore it from Settings › Backup and server") })(f.absolutePath)
        else -> {
            if (f.extension == "conf") { acts["vpnfile"]?.invoke(""); return }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val type = if (f.extension == "apk") "application/vnd.android.package-archive" else MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { activity?.startActivity(i) }.onFailure { toast("No app on this TV opens ${f.extension.ifEmpty { "this kind of" }} files") }
        }
    }
}

/** Deleting moves things to a hidden trash, so Back can undo it. */
fun Ctl.fDelete(items: List<File>) {
    val st = fs()
    val trash = File(Files.root(this), ".trash/${System.currentTimeMillis()}").apply { mkdirs() }
    val moved = items.mapNotNull { f -> File(trash, f.name).let { t -> if (f.renameTo(t)) f to t else null } }
    st.sel = null; st.gen++
    if (moved.isEmpty()) { toast("Could not delete that here"); return }
    undoable("Deleted " + if (moved.size == 1) moved[0].first.name else "${moved.size} items") { moved.forEach { (o, t) -> t.renameTo(o) }; st.gen++ }
}

fun Ctl.fPaste(dir: File) {
    val st = fs(); val (op, items) = st.clip ?: return
    if (items.any { dir.path.startsWith(it.path) }) { toast("A folder cannot go inside itself"); return }
    val added = mutableListOf<Pair<File, File>>()
    items.forEach { f ->
        val to = uniq(dir, f.name)
        val ok = if (op == "cut") (f.renameTo(to) || (f.copyRecursively(to) && f.deleteRecursively())) else f.copyRecursively(to)
        if (ok) added += f to to
    }
    st.clip = null; st.gen++
    undoable("${if (op == "cut") "Moved" else "Copied"} ${added.size} ${if (added.size == 1) "item" else "items"}") {
        added.forEach { (o, t) -> if (op == "cut") t.renameTo(o) else t.deleteRecursively() }; st.gen++
    }
}

@Composable
private fun FileThumb(f: File, w: Int, h: Int) {
    val k = FK[kindOf(f)]!!
    val st = LocalCtl.current.fs()
    Box(Modifier.size(w.u, h.u).clip(RoundedCornerShape(14.u)).background(Brush.linearGradient(listOf(Color(k[2] as Long), Color(k[1] as Long)))), contentAlignment = Alignment.Center) {
        if (kindOf(f) == "image" && f.length() < 30_000_000) UserImage(f.absolutePath, Modifier.fillMaxSize())
        else Glyph(k[0] as String, Modifier.size((minOf(w, h) * .4f).u), Color.White)
        st.sel?.let { s -> Box(Modifier.align(Alignment.TopEnd).padding(8.u).size(26.u).clip(CircleShape).background(if (f in s) LocalLook.current.acc else Color(0x66000000)), contentAlignment = Alignment.Center) { if (f in s) T("✓", 15, 800, Color.Black) } }
        if (f.isFile && f.lastModified() > st.newSince && f.parentFile == Files.dir(LocalCtl.current, "downloads"))
            T("New", 12, 800, Color.Black, Modifier.align(Alignment.TopStart).padding(8.u).clip(RoundedCornerShape(8.u)).background(LocalLook.current.acc).padding(horizontal = 8.u, vertical = 2.u))
        if (st.clip?.first == "cut" && f in st.clip!!.second) T("Moving", 13, 800, Color.White, Modifier.align(Alignment.BottomStart).padding(8.u))
    }
}

@Composable
private fun FileCard(f: File, def: Boolean) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var fo by remember { mutableStateOf(false) }
    Column(Modifier.scale(focusScale(fo, 1.06f)).tv("fi${f.path}", { ctl.fOpen(f) }, onMenu = { ctl.push("fmenu", "f" to f) }, def = def, onFocus = { fo = it })) {
        Box(if (fo) Modifier.background(look.ring, RoundedCornerShape(17.u)).padding(3.u) else Modifier.padding(3.u)) { FileThumb(f, 184, 112) }
        T(f.name, 15, 700, modifier = Modifier.width(190.u).padding(top = 6.u))
        T(if (f.isDirectory) "${f.list()?.size ?: 0} items" else "${FK[kindOf(f)]!![3]} · ${fmtSize(f.length())}", 13, 500, look.tmut)
    }
}

@Composable
private fun FileRow(f: File, def: Boolean) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var fo by remember { mutableStateOf(false) }
    val st = ctl.fs()
    Row(Modifier.fillMaxWidth().tv("fi${f.path}", { ctl.fOpen(f) }, onMenu = { ctl.push("fmenu", "f" to f) }, def = def, onFocus = { fo = it })
        .clip(RoundedCornerShape(12.u)).background(if (fo) look.sel else Color.Transparent).padding(horizontal = 14.u, vertical = 8.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
        val fg = if (fo) look.selfg else look.tfg
        val k = FK[kindOf(f)]!!
        Box(Modifier.size(36.u).clip(RoundedCornerShape(8.u)).background(Color(k[2] as Long)), contentAlignment = Alignment.Center) { Glyph(k[0] as String, Modifier.size(20.u), Color.White) }
        if (st.sel != null) T(if (f in st.sel!!) "✓" else "○", 16, 800, fg)
        T(f.name, 16, 700, fg, Modifier.weight(1f))
        T(k[3] as String, 14, 500, fg.copy(alpha = .75f), Modifier.width(140.u))
        T(if (f.isDirectory) "${f.list()?.size ?: 0} items" else fmtSize(f.length()), 14, 500, fg.copy(alpha = .75f), Modifier.width(110.u))
        T(fWhen(f), 14, 500, fg.copy(alpha = .75f), Modifier.width(140.u))
    }
}

@Composable
fun FileMenu(l: Layer) {
    val ctl = LocalCtl.current
    val f = l.d["f"] as File
    val st = ctl.fs()
    val main = ctl.places().any { it.second == f }
    val rows = buildList<Pair<String, () -> Unit>> {
        add("Open" to { ctl.pop(); ctl.fOpen(f) })
        add("Select" to { ctl.pop(); st.sel = setOf(f) })
        add("Copy" to { ctl.pop(); st.clip = "copy" to listOf(f); ctl.toast("Open the folder you want, then choose Copy here") })
        if (!main) add("Move" to { ctl.pop(); st.clip = "cut" to listOf(f); ctl.toast("Open the folder you want, then choose Move here") })
        add("Rename" to { ctl.pop(); ctl.push("kb", "t" to "Rename", "v" to f.name, "cb" to { v: String ->
            val n = v.trim(); if (n.isNotEmpty()) { val t = File(f.parentFile, n); if (!t.exists() && f.renameTo(t)) { st.gen++; ctl.toast("Renamed to $n") } else ctl.toast("A file with that name is already there") }
        }) })
        if (ctl.acts["sendpc"] != null) add("Send to PC" to { ctl.pop(); ctl.acts["sendpc"]!!(f.absolutePath) })
        add("Details" to { ctl.pop(); ctl.push("finfo", "f" to f) })
        if (!main) add("Delete" to { ctl.pop(); ctl.fDelete(listOf(f)) })
    }
    MenuCard(f.name, if (f.isDirectory) "Folder · ${f.list()?.size ?: 0} items" else "${FK[kindOf(f)]!![3]} · ${fmtSize(f.length())}", rows, danger = setOf(rows.lastIndex).filter { !main }.toSet())
}

@Composable
fun FileInfo(l: Layer) {
    val ctl = LocalCtl.current
    val f = l.d["f"] as File
    val size = remember(f) { fBytes(f) }
    CardBox("Details", f.name) {
        listOf("Kind" to (FK[kindOf(f)]!![3] as String), "Size" to fmtSize(size), "Changed" to fWhen(f), "Where" to f.parent.orEmpty()).forEach { (a, b) ->
            Row(Modifier.padding(horizontal = 16.u, vertical = 6.u)) { T(a, 16, 700, modifier = Modifier.width(120.u)); T(b, 15, 500, LocalLook.current.tmut, lines = 3) }
        }
        Box(Modifier.padding(16.u)) { Btn("Done", "fiok", def = true) { ctl.pop() } }
    }
}
