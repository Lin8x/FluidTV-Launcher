package io.github.lin8x.fluidtv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import io.github.lin8x.fluidtv.feature.requestPerm
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.with
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import io.github.lin8x.fluidtv.feature.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun AppsScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val F: Map<String, (io.github.lin8x.fluidtv.data.Item) -> Boolean> = linkedMapOf(
        "All" to { _ -> true }, "TV apps" to { it.src == "android" && it.desc.startsWith("Opens") }, "Games" to { it.game },
        "Phone apps" to { it.src == "android" && !it.desc.startsWith("Opens") }, "Web" to { it.src == "web" }, "Photos" to { it.src == "photo" },
        "FluidTV" to { it.src == "sys" }, "Pinned" to { ctl.list("pins").contains(it.id) }, "Hidden" to { ctl.list("hidden").contains(it.id) },
    )
    val hidden = ctl.list("hidden")
    val list = remember(ctl.items, ctl.aF, ctl.aSort, ctl.S) {
        var L = ctl.items.values.filter { (F[ctl.aF] ?: { true })(it) && (ctl.aF == "Hidden" || !hidden.contains(it.id)) && (ctl.aF == "Hidden" || ctl.vis(it.id)) }
        L = when (ctl.aSort) {
            "Recently added" -> L.sortedByDescending { it.installed }
            "Most used" -> { val r = ctl.repo.mostUsedPackages(); L.sortedBy { r.indexOf(it.pkg).let { i -> if (i < 0) 9999 else i } } }
            else -> L.sortedBy { ctl.nm(it.id).lowercase() }
        }
        L.map { it.id }
    }
    Box(Modifier.fillMaxSize()) {
        Header("All apps", "${list.size} items · TV apps, games, phone apps, web apps and photos")
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.u, end = 52.u)) { TopWidgets() }
        Row(Modifier.padding(start = 64.u, top = 118.u).focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            F.keys.forEach { f -> Chip(f, "af$f", cur = f == ctl.aF) { ctl.aF = f } }
            Chip("Sort: ${ctl.aSort}", "sort") { val o = listOf("A to Z", "Recently added", "Most used"); ctl.aSort = o[(o.indexOf(ctl.aSort) + 1) % 3] }
            Chip("+ Web app", "addweb") { ctl.push("kb", "t" to "Website address", "v" to "https://", "url" to true, "cb" to { v: String -> ctl.addWebApp(v) }) }
        }
        val (w, h) = tileDim(look)
        if (list.isEmpty()) T("Nothing here yet.", 18, 500, look.tmut, Modifier.padding(start = 64.u, top = 190.u))
        LazyVerticalGrid(GridCells.Adaptive((w + 30).u), Modifier.padding(top = 162.u), contentPadding = PaddingValues(start = 64.u, end = 64.u, top = 26.u, bottom = 90.u),
            horizontalArrangement = Arrangement.spacedBy(10.u), verticalArrangement = Arrangement.spacedBy(if (look.names == "Never") 30.u else 20.u)) {
            items(list, key = { it }) { id -> Tile(id, null, key = "a$id", def = id == list.first()) }
        }
        Hint("OK" to "open", "Menu" to "pin, hide, edit icon", "Back" to "home", modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun CatsScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val cats = ctl.cats()
    if (ctl.cmCat >= cats.size) ctl.cmCat = (cats.size - 1).coerceAtLeast(0)
    val c = cats.getOrNull(ctl.cmCat)
    val (w, h) = tileDim(look)
    Box(Modifier.fillMaxSize()) {
        Header("Categories", "Add, rename, reorder, hide or remove the rows on your home screen")
        LazyColumn(Modifier.padding(start = 52.u, top = 130.u).width(340.u).fillMaxHeight().focusGroup(), contentPadding = PaddingValues(bottom = 80.u)) {
            itemsIndexed(cats) { k, x ->
                Box(Modifier.onFocusChanged { if (it.hasFocus) ctl.cmCat = k }) { SRow("c$k", x["n"].s() + (if (x["smart"] != null) "  · Smart" else "") + (if (x["off"].b()) "  · Hidden" else ""), def = k == ctl.cmCat,
                    onClick = { ctl.push("cmenu", "c" to k) }, onMenu = { ctl.push("cmenu", "c" to k) }, right = {
                    T(if (x["smart"] != null) "auto" else "${x["it"].strs().size}", 15, 600, LocalFg.current.copy(alpha = .7f))
                }) }
            }
            item { SRow("cnew", "+ New category") { ctl.push("newcat") } }
        }
        if (c != null) Column(Modifier.padding(start = 420.u, top = 130.u)) {
            T(c["n"].s(), 24, 800)
            T(if (c["smart"] != null) "Smart: ${c["smart"].s()} · fills itself" else "${c["it"].strs().size} items · press Menu on a tile to move or remove it", 15, 500, look.tmut)
            val ids = ctl.catItems(c)
            LazyVerticalGrid(GridCells.Adaptive((w + 26).u), Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.u, end = 52.u, bottom = 90.u),
                horizontalArrangement = Arrangement.spacedBy(8.u), verticalArrangement = Arrangement.spacedBy(16.u)) {
                items(ids, key = { it }) { id -> Tile(id, ctl.cmCat, key = "ci$id", onClick = { ctl.push("imenu", "i" to id, "ci" to ctl.cmCat) }) }
                if (c["smart"] == null) {
                    item(key = "cadd") { AddTile("cadd", "Add apps", "plus", w, h) {
                        ctl.push("apppick", "t" to "Apps in ${c["n"].s()}", "sub" to "Tick what belongs in this category", "sel" to c["it"].strs(), "sys" to true,
                            "cb" to { v: List<String> -> ctl.updateCat(ctl.cmCat) { it.with("it", io.github.lin8x.fluidtv.data.js(v)) } })
                    } }
                    item(key = "cphoto") { AddTile("cphoto", "Add a photo", "image", w, h) { ctl.addPhotoFlow(ctl.cmCat) } }
                }
            }
        }
        Hint("OK" to "on a category: rename, move, hide, remove", "Right" to "edit what is inside", "Back" to "home", modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun AddTile(key: String, label: String, glyph: String, w: Int, h: Int, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.scale(focusScale(f, 1.08f)).tv(key, onClick, onFocus = { f = it }).size(w.u, h.u).clip(tileShape(look, w.u, h.u))
            .background(if (f) look.sel else look.card), contentAlignment = Alignment.Center) {
            Glyph(glyph, Modifier.size((minOf(w, h) * .4f).u), if (f) look.selfg else look.tmut)
        }
        T(label, 15, 600, look.tmut, Modifier.padding(top = 10.u))
    }
}

/** Pick a category, then an image, then place it (mockup addPhoto). */
fun Ctl.addPhotoFlow(ci: Any? = null) {
    val pick = { target: Any ->
        push("imgpick", "cb" to { path: String -> addPhoto(path, File(path).nameWithoutExtension.take(30), target) })
    }
    if (ci != null) pick(ci) else push("catpick", "t" to "Add a photo to…", "sub" to "Then pick the image and move it where you want it", "cb" to { v: Any -> pick(v) })
}

/** Images FluidTV can see: its own folder first, then Pictures, DCIM and Download. */
fun findImages(ctl: Ctl): List<File> {
    val ext = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")
    val roots = listOf(Files.root(ctl), File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES).path),
        File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM).path),
        File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).path))
    return roots.flatMap { r -> runCatching { r.walkTopDown().maxDepth(4).filter { it.isFile && it.extension.lowercase() in ext }.take(300).toList() }.getOrDefault(emptyList()) }
        .distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }.take(300)
}

/** Copies a picked image into FluidTV's private storage, scaled to the screen. */
suspend fun importImage(ctl: Ctl, src: File): String = withContext(Dispatchers.IO) {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(src.path, o)
    var s = 1; while (o.outWidth / s > 2560 || o.outHeight / s > 1440) s *= 2
    val b = BitmapFactory.decodeFile(src.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: error("Not an image")
    val dir = File(ctl.ctx.filesDir, "images").apply { mkdirs() }
    val out = File(dir, UUID.randomUUID().toString() + ".jpg")
    out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    b.recycle(); out.absolutePath
}

@Composable
fun ImagePick(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val imgs by androidx.compose.runtime.produceState<List<File>?>(null) { value = withContext(Dispatchers.IO) { findImages(ctl) } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .97f))) {
        Header("Choose a photo", "From your FluidTV folder, Pictures, DCIM and Download. Send one from your phone and it shows up here.")
        val list = imgs
        when {
            list == null -> T("Looking for pictures…", 18, 500, look.tmut, Modifier.padding(start = 64.u, top = 150.u))
            list.isEmpty() -> Column(Modifier.padding(start = 64.u, top = 150.u)) {
                T("No pictures found. Allow \"Photos, videos and files\", or send one from your phone.", 18, 500, look.tmut, lines = 2)
                Row(Modifier.padding(top = 14.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
                    Btn("Allow access", "ipa", def = true) { ctl.requestPerm("files") }
                    Btn("Close", "ipc") { ctl.pop() }
                }
            }
            else -> LazyVerticalGrid(GridCells.Adaptive(220.u), Modifier.padding(top = 130.u), contentPadding = PaddingValues(start = 64.u, end = 64.u, bottom = 60.u),
                horizontalArrangement = Arrangement.spacedBy(20.u), verticalArrangement = Arrangement.spacedBy(20.u)) {
                items(list, key = { it.absolutePath }) { f ->
                    var fo by remember { mutableStateOf(false) }
                    Column(Modifier.scale(focusScale(fo)).tv("ip${f.absolutePath.hashCode()}", {
                        scope.launch {
                            runCatching { importImage(ctl, f) }.onSuccess { p -> ctl.pop(); l.cb<(String) -> Unit>()?.invoke(p) }
                                .onFailure { ctl.toast("That file could not be opened as a picture") }
                        }
                    }, def = f == list.first(), onFocus = { fo = it })) {
                        Box(Modifier.size(220.u, 124.u).clip(RoundedCornerShape(12.u)).background(look.card)
                            .then(if (fo) Modifier.background(look.sel) else Modifier).padding(if (fo) 3.u else 0.u)) {
                            UserImage(f.absolutePath, Modifier.fillMaxSize().clip(RoundedCornerShape(10.u)))
                        }
                        T(f.name, 13, 600, if (fo) look.tfg else look.tmut, Modifier.width(220.u).padding(top = 6.u))
                    }
                }
            }
        }
    }
}

