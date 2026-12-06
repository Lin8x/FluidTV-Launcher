package io.github.lin8x.fluidtv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.view.KeyEvent as AKey
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.Profile
import io.github.lin8x.fluidtv.feature.Remote
import io.github.lin8x.fluidtv.feature.requestPerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Profile pictures (mockup v6l). A picture is kept twice, both sealed with the Keystore key in
 * files/avatars: the source (at most 1024 px, so "Move and zoom" can be changed later) and the
 * 256 px WebP that is shown. Profile.crop remembers zoom and offset. Built-in avatars are drawn
 * ("builtin:0".."builtin:7"), nothing to download.
 */

val PROFILE_COLOURS = listOf(0xFF6A3CF5, 0xFFFF7A45, 0xFF25C08F, 0xFF2FA6E8, 0xFFE0467C, 0xFFF2A23A, 0xFF5C667C, 0xFF8C4DFF)
val BUILTIN_NAMES = listOf("Fox", "Bear", "Frog", "Owl", "Bunny", "Lion", "Robot", "Alien")
private val BUILTIN_BG = listOf(0xFFF07A2A, 0xFF8A5A3C, 0xFF3FAE5A, 0xFF7A5AB8, 0xFFE58FB0, 0xFFE0A93A, 0xFF7C8796, 0xFF6BC24A)

private val picCache = HashMap<String, ImageBitmap>()
fun avatarDir(ctl: Ctl) = File(ctl.ctx.filesDir, "avatars").apply { mkdirs() }
private fun openSealed(ctl: Ctl, name: String): ByteArray? = runCatching { Crypto.openLocal(File(avatarDir(ctl), name).readBytes()) }.getOrNull()

fun loadPic(ctl: Ctl, name: String): ImageBitmap? = picCache[name] ?: openSealed(ctl, name)?.let { b ->
    BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
}?.also { picCache[name] = it }

/** Raw bytes of every stored picture, for backups (which bring their own encryption). */
fun allPicBytes(ctl: Ctl): Map<String, ByteArray> = avatarDir(ctl).listFiles().orEmpty().mapNotNull { f -> openSealed(ctl, f.name)?.let { f.name to it } }.toMap()
fun putPicBytes(ctl: Ctl, name: String, b: ByteArray) = File(avatarDir(ctl), name).writeBytes(Crypto.sealLocal(b))

private fun webp(b: Bitmap, q: Int = 88): ByteArray = java.io.ByteArrayOutputStream().also {
    @Suppress("DEPRECATION") b.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, q, it)
}.toByteArray()

/** Deletes picture files no profile uses any more (after undo can no longer need them). */
fun Ctl.tidyPics() = later(8000) {
    val used = profiles.flatMap { listOf(it.pic, it.picSrc) }.toSet()
    avatarDir(this).listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
}

@Composable
fun Avatar(p: Profile, size: Int, fontSize: Int = (size * 0.5).toInt()) {
    val ctl = LocalCtl.current
    val pic = p.pic
    Box(Modifier.size(size.u).clip(CircleShape).background(Color(p.c)), contentAlignment = Alignment.Center) {
        when {
            pic.startsWith("builtin:") -> Canvas(Modifier.fillMaxSize().padding((size * .06f).u).clip(CircleShape)) { drawAnimal(pic.removePrefix("builtin:").toIntOrNull() ?: 0) }
            pic.endsWith(".bin") -> {
                val bmp by produceState(picCache[pic], pic) { if (value == null) value = withContext(Dispatchers.IO) { loadPic(ctl, pic) } }
                bmp?.let { Image(it, p.n, Modifier.fillMaxSize().padding((size * .04f).u).clip(CircleShape), contentScale = ContentScale.Crop) } ?: Letter(p, size, fontSize)
            }
            else -> Letter(p, size, fontSize)
        }
    }
}

@Composable
private fun Letter(p: Profile, size: Int, fontSize: Int) {
    if (p.kind == "guest") Glyph("user", Modifier.size((size * .6).u), Color.White)
    else T(p.n.take(1).uppercase().ifEmpty { "?" }, fontSize, 800, Color.White)
}

/** The eight built-in avatars: a coloured square, a lighter round face, ears or features, two eyes and a smile. */
fun DrawScope.drawAnimal(k: Int) {
    val s = size.minDimension; val c = Offset(size.width / 2, size.height / 2)
    val bg = Color(BUILTIN_BG[k.coerceIn(0, 7)]); val face = lerp(bg, Color.White, .45f); val dark = Color(0xFF1B1E26)
    drawRect(bg)
    val r = s * .3f; val fc = c + Offset(0f, s * .06f)
    when (k) {
        0 -> { tri(fc + Offset(-r * .95f, -r * .55f), r * .55f, face); tri(fc + Offset(r * .95f, -r * .55f), r * .55f, face) }  // fox ears
        1 -> { drawCircle(face, r * .38f, fc + Offset(-r * .8f, -r * .8f)); drawCircle(face, r * .38f, fc + Offset(r * .8f, -r * .8f)) }
        2 -> { drawCircle(face, r * .36f, fc + Offset(-r * .5f, -r * .85f)); drawCircle(face, r * .36f, fc + Offset(r * .5f, -r * .85f)) }
        3 -> { tri(fc + Offset(-r * .7f, -r * .8f), r * .4f, face); tri(fc + Offset(r * .7f, -r * .8f), r * .4f, face) }
        4 -> { drawOval(face, fc + Offset(-r * .7f, -r * 2.1f), Size(r * .45f, r * 1.3f)); drawOval(face, fc + Offset(r * .25f, -r * 2.1f), Size(r * .45f, r * 1.3f)) }
        5 -> drawCircle(lerp(bg, Color(0xFF8A4A10), .5f), r * 1.45f, fc)                                                      // lion mane
        6 -> { drawLine(face, fc + Offset(0f, -r), fc + Offset(0f, -r * 1.55f), s * .03f); drawCircle(Color(0xFFFF6B6B), s * .04f, fc + Offset(0f, -r * 1.6f)) }
        7 -> { drawLine(face, fc + Offset(-r * .4f, -r * .8f), fc + Offset(-r * .8f, -r * 1.5f), s * .025f); drawLine(face, fc + Offset(r * .4f, -r * .8f), fc + Offset(r * .8f, -r * 1.5f), s * .025f)
               drawCircle(face, s * .045f, fc + Offset(-r * .8f, -r * 1.5f)); drawCircle(face, s * .045f, fc + Offset(r * .8f, -r * 1.5f)) }
    }
    if (k == 6) drawRoundRect(face, fc - Offset(r, r), Size(r * 2, r * 2), androidx.compose.ui.geometry.CornerRadius(r * .3f)) else drawCircle(face, r, fc)
    if (k == 0) drawOval(Color.White.copy(alpha = .9f), fc + Offset(-r * .55f, r * .05f), Size(r * 1.1f, r * .75f))   // fox muzzle
    if (k == 3) { drawCircle(Color.White, r * .34f, fc + Offset(-r * .4f, -r * .15f)); drawCircle(Color.White, r * .34f, fc + Offset(r * .4f, -r * .15f)) }
    val eyeR = if (k == 7) r * .2f else r * .12f
    drawCircle(dark, eyeR, fc + Offset(-r * .4f, -r * .15f)); drawCircle(dark, eyeR, fc + Offset(r * .4f, -r * .15f))
    if (k == 3) tri(fc + Offset(0f, r * .12f), r * .16f, Color(0xFFF2A23A), down = true)
    drawArc(dark, 20f, 140f, false, fc + Offset(-r * .35f, r * .05f), Size(r * .7f, r * .5f), style = Stroke(s * .025f))
}

private fun DrawScope.tri(at: Offset, h: Float, col: Color, down: Boolean = false) {
    val p = Path(); val d = if (down) 1 else -1
    p.moveTo(at.x - h * .6f, at.y); p.lineTo(at.x + h * .6f, at.y); p.lineTo(at.x, at.y + d * h); p.close(); drawPath(p, col)
}

// ---------------------------------------------------------------- edit panel

fun Ctl.editProfile(id: String) = push("pedit", "id" to id)

@Composable
fun ProfileEdit(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val p = ctl.profiles.firstOrNull { it.id == l.d["id"] } ?: run { ctl.pop(); return }
    val hasPic = p.pic.isNotEmpty()
    Side("Edit profile", null) {
        item {
            Row(Modifier.padding(start = 16.u, bottom = 14.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.u)) {
                Avatar(p, 84, 40)
                Column { T(p.n, 22, 800); T(when (p.kind) { "owner" -> "Owner"; "kids" -> "Kids profile"; "guest" -> "Guest"; else -> "Profile" }, 15, 600, look.tmut) }
            }
        }
        item { SRow("pe_pic", if (hasPic) "Change picture" else "Add a picture", def = true, glyph = "image", right = { T(if (hasPic) "Photo" else "Letter", 16, 600) }) { ctl.push("picpick", "id" to p.id, "tab" to 0) } }
        if (p.picSrc.isNotEmpty()) item { SRow("pe_crop", "Move and zoom", glyph = "layers") { ctl.push("pcrop", "id" to p.id, "src" to "sealed:${p.picSrc}") } }
        if (hasPic) item { SRow("pe_rm", "Remove picture", "Back within 5 seconds brings it back", danger = true, glyph = "trash") {
            val old = p; ctl.setProfile(p.id) { it.copy(pic = "", picSrc = "", crop = "") }
            ctl.undoable("Picture removed") { ctl.setProfile(p.id) { it.copy(pic = old.pic, picSrc = old.picSrc, crop = old.crop) } }; ctl.tidyPics()
        } }
        if (p.kind != "guest") item { SRow("pe_name", "Name", right = { T(p.n, 16, 600) }) {
            ctl.push("kb", "t" to "Profile name", "v" to p.n, "cb" to { v: String -> if (v.isNotBlank()) ctl.setProfile(p.id) { it.copy(n = v.trim().take(24)) } })
        } }
        item { SecHead("Colour") }
        item {
            Row(Modifier.padding(horizontal = 16.u, vertical = 6.u).focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.u)) {
                PROFILE_COLOURS.forEachIndexed { k, c ->
                    var f by remember { mutableStateOf(false) }
                    Box(Modifier.scale(focusScale(f, 1.2f)).tv("pc$k", { ctl.setProfile(p.id) { it.copy(c = c) } }, onFocus = { f = it }).size(40.u).clip(CircleShape).background(Color(c))
                        .then(if (f || p.c == c) Modifier.border(3.u, if (f) look.ring else look.tfg, CircleShape) else Modifier))
                }
            }
        }
        item { Note("The colour shows behind the letter, or around and behind the picture.") }
    }
}

/** Settings › Profiles › Pictures, names and colours. */
@Composable
fun ProfileList() {
    val ctl = LocalCtl.current
    MenuCard("Pictures, names and colours", "Pick a profile to edit", ctl.visibleProfiles().map { p -> "Edit ${p.n}" to { ctl.pop(); ctl.editProfile(p.id) } }, 520)
}

// ---------------------------------------------------------------- picture source

fun usbRoots(ctl: Ctl): List<File> = if (Build.VERSION.SDK_INT >= 30)
    ctl.ctx.getSystemService(StorageManager::class.java).storageVolumes.filter { it.isRemovable }.mapNotNull { it.directory } else emptyList()

private fun imagesIn(roots: List<File>): List<File> = roots.flatMap { r ->
    runCatching { r.walkTopDown().maxDepth(4).filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic") }.take(200).toList() }.getOrDefault(emptyList())
}.sortedByDescending { it.lastModified() }.take(200)

suspend fun copyIn(ctl: Ctl, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val f = File(ctl.ctx.cacheDir, "pick-${System.currentTimeMillis()}")
        ctl.ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }; f.absolutePath
    }.getOrNull()
}

/** "Picture for <name>": This TV, Phone, USB drive, Avatars. */
@Composable
fun PicturePick(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val id = l.d["id"] as String
    val p = ctl.profiles.firstOrNull { it.id == id } ?: run { ctl.pop(); return }
    val tab = (l.d["tab"] as? Int) ?: 0
    val crop = { path: String -> ctl.pop(); ctl.push("pcrop", "id" to id, "src" to path) }
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .97f))) {
        Header("Picture for ${p.n}", null)
        Row(Modifier.padding(start = 64.u, top = 100.u).focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            listOf("This TV", "Phone", "USB drive", "Avatars").forEachIndexed { k, t ->
                Box(Modifier.onFocusChanged { if (it.hasFocus && tab != k) l.d["tab"] = k }) { Chip(t, "pt$k", cur = k == tab, def = k == tab) { l.d["tab"] = k } }
            }
        }
        Box(Modifier.padding(start = 64.u, end = 64.u, top = 160.u)) {
            when (tab) {
                0, 2 -> {
                    val roots = if (tab == 0) listOf(io.github.lin8x.fluidtv.feature.Files.root(ctl), File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES).path),
                        File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM).path)) else usbRoots(ctl)
                    val imgs by produceState<List<File>?>(null, tab) { value = withContext(Dispatchers.IO) { imagesIn(roots) } }
                    Column {
                        if (tab == 0) Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                            Btn("Browse with Android's file picker", "pbrowse") {
                                ctl.askImage { uri -> if (uri != null) ctl.scope.launch { copyIn(ctl, uri)?.let(crop) ?: ctl.toast("That file could not be opened as a picture") } }
                            }
                            if (imgs?.isEmpty() == true) Btn("Allow access to pictures", "pallow") { ctl.requestPerm("files") { l.d["tab"] = 0; ctl.refocus++ } }
                        }
                        val L = imgs
                        when {
                            L == null -> T("Looking for pictures…", 17, 500, look.tmut, Modifier.padding(top = 20.u))
                            L.isEmpty() && tab == 2 -> T(if (roots.isEmpty()) "No USB drive connected · Plug one in and its photos show here." else "No photos on the USB drive.", 18, 600, look.tmut, Modifier.padding(top = 20.u))
                            L.isEmpty() -> T("No pictures in Files › Pictures yet. Send one from your phone, or browse with Android's file picker.", 18, 600, look.tmut, Modifier.padding(top = 20.u), lines = 2)
                            else -> LazyVerticalGrid(GridCells.Adaptive(200.u), Modifier.padding(top = 18.u), contentPadding = PaddingValues(bottom = 60.u),
                                horizontalArrangement = Arrangement.spacedBy(18.u), verticalArrangement = Arrangement.spacedBy(18.u)) {
                                items(L, key = { it.absolutePath }) { f ->
                                    var fo by remember { mutableStateOf(false) }
                                    Box(Modifier.scale(focusScale(fo)).tv("pi${f.absolutePath.hashCode()}", { crop(f.absolutePath) }, def = tab == 2 && f == L.first(), onFocus = { fo = it })
                                        .size(200.u, 130.u).clip(RoundedCornerShape(12.u)).then(if (fo) Modifier.border(3.u, look.ring, RoundedCornerShape(12.u)) else Modifier)) {
                                        UserImage(f.absolutePath, Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> PhoneTab(id) { path -> crop(path) }
                else -> Column {
                    FlowRowCompat(8, 22) { k ->
                        var fo by remember { mutableStateOf(false) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.scale(focusScale(fo, 1.12f)).tv("av$k", {
                                val old = p; ctl.setProfile(id) { it.copy(pic = "builtin:$k", picSrc = "", crop = "") }; ctl.pop(); ctl.tidyPics()
                                ctl.undoable("${BUILTIN_NAMES[k]} is now ${p.n}'s picture") { ctl.setProfile(id) { it.copy(pic = old.pic, picSrc = old.picSrc, crop = old.crop) } }
                            }, def = tab == 3 && k == 0, onFocus = { fo = it }).size(130.u).clip(RoundedCornerShape(24.u))
                                .then(if (fo) Modifier.border(4.u, look.ring, RoundedCornerShape(24.u)) else Modifier)) { Canvas(Modifier.fillMaxSize()) { drawAnimal(k) } }
                            T(BUILTIN_NAMES[k], 16, 700, modifier = Modifier.padding(top = 6.u))
                        }
                    }
                    T("Built into FluidTV. Nothing to download.", 15, 500, look.tmut, Modifier.padding(top = 16.u))
                }
            }
        }
    }
}

@Composable
private fun PhoneTab(id: String, onPicture: (String) -> Unit) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    LaunchedEffect(Unit) { Remote.start(ctl) }
    DisposableEffect(id) { Remote.pictureFor = { path -> ctl.scope.launch { onPicture(path) } }; onDispose { Remote.pictureFor = null } }
    val url = Remote.url(ctl); val base = Remote.base(ctl)
    Row(horizontalArrangement = Arrangement.spacedBy(36.u)) {
        if (url != null) Qr(url, 240)
        Column(Modifier.width(560.u)) {
            T(base ?: "This TV is not on a network right now", 30, 800, look.acc, lines = 2)
            T("Pairing code ${Remote.code}", 20, 700)
            Spacer(Modifier.height(14.u))
            listOf("Scan the code with your phone's camera, or type the address in your phone's browser.", "Tap Choose photo and pick one.", "It appears here, ready to crop.")
                .forEachIndexed { k, s -> T("${k + 1}. $s", 17, 500, lines = 2, modifier = Modifier.padding(bottom = 6.u)) }
            T("Your phone must be on the same Wi-Fi as the TV. The photo is stored only in this profile.", 15, 500, look.tmut, Modifier.padding(top = 8.u), lines = 2)
            Spacer(Modifier.height(16.u))
            Btn("Close", "phx", def = true) { ctl.pop() }
        }
    }
}

// ---------------------------------------------------------------- move and zoom

/** Draws [img] the way the crop screen positions it, in a square of [side] mockup px. */
@Composable
private fun Cropped(img: ImageBitmap, zoom: Float, ox: Float, oy: Float, side: Int, view: Float, modifier: Modifier = Modifier) {
    val cover = view / minOf(img.width, img.height)
    Box(modifier.size(side.u).clip(CircleShape)) {
        Image(img, null, Modifier.size(side.u).graphicsLayer {
            val k = side / view                                // this preview's size relative to the crop square
            scaleX = cover * zoom * img.width * k / (side.toFloat()); scaleY = cover * zoom * img.height * k / side.toFloat()
            translationX = ox * size.width / view; translationY = oy * size.width / view
        }, contentScale = ContentScale.FillBounds)
    }
}

@Composable
fun PicCrop(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val id = l.d["id"] as String; val src = l.d["src"] as String
    val p = ctl.profiles.firstOrNull { it.id == id } ?: run { ctl.pop(); return }
    val bmp by produceState<Bitmap?>(null, src) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (src.startsWith("sealed:")) openSealed(ctl, src.removePrefix("sealed:"))!!.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                else {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(src, o)
                    var s = 1; while (o.outWidth / s > 2048 || o.outHeight / s > 2048) s *= 2
                    BitmapFactory.decodeFile(src, BitmapFactory.Options().apply { inSampleSize = s })?.let { b ->
                        val m = maxOf(b.width, b.height); if (m > 1024) Bitmap.createScaledBitmap(b, b.width * 1024 / m, b.height * 1024 / m, true) else b
                    }
                }
            }.getOrNull()
        }
    }
    val view = 300f
    val saved = p.crop.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { src.startsWith("sealed:") && it.size == 3 }
    var zoom by remember { mutableFloatStateOf(saved?.get(0) ?: 1f) }
    var ox by remember { mutableFloatStateOf(saved?.get(1) ?: 0f) }; var oy by remember { mutableFloatStateOf(saved?.get(2) ?: 0f) }
    var moving by remember { mutableStateOf(false) }
    CardBox("Move and zoom", "OK on the picture to move it with the arrows. Zoom from 1× to 3×.", 900) {
        val b = bmp ?: run { T("Opening the picture…", 18, 600, modifier = Modifier.padding(16.u)); return@CardBox }
        val img = remember(b) { b.asImageBitmap() }
        val cover = view / minOf(b.width, b.height)
        fun clamp() {
            val w = b.width * cover * zoom; val h = b.height * cover * zoom
            ox = ox.coerceIn(-(w - view) / 2, (w - view) / 2); oy = oy.coerceIn(-(h - view) / 2, (h - view) / 2)
        }
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(30.u)) {
            var f by remember { mutableStateOf(false) }
            Box(Modifier.size(view.u).tv("crop", { moving = !moving }, onFocus = { f = it; if (!it) moving = false })
                .onPreviewKeyEvent { e ->
                    if (!moving || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = 10f * (1 + minOf(e.nativeKeyEvent.repeatCount, 5))
                    when (e.nativeKeyEvent.keyCode) {
                        AKey.KEYCODE_DPAD_LEFT -> ox += step; AKey.KEYCODE_DPAD_RIGHT -> ox -= step
                        AKey.KEYCODE_DPAD_UP -> oy += step; AKey.KEYCODE_DPAD_DOWN -> oy -= step
                        else -> return@onPreviewKeyEvent false
                    }
                    clamp(); true
                }.background(Color.Black)) {
                // The whole square, dimmed, then the circle that will be kept.
                Box(Modifier.size(view.u).graphicsLayer { alpha = .35f }) {
                    Image(img, null, Modifier.size(view.u).graphicsLayer {
                        scaleX = cover * zoom * b.width / view; scaleY = cover * zoom * b.height / view
                        translationX = ox * size.width / view; translationY = oy * size.width / view
                    }, contentScale = ContentScale.FillBounds)
                }
                Cropped(img, zoom, ox, oy, view.toInt(), view)
                Box(Modifier.size(view.u).border(4.u, if (moving) look.acc else if (f) look.ring else Color.Transparent, CircleShape))
                if (moving) T("Moving · arrows, then OK", 14, 800, Color.Black, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.u)
                    .clip(CircleShape).background(look.acc).padding(horizontal = 12.u, vertical = 4.u))
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.u)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                    Btn("Zoom out", "zout") { zoom = (zoom - .2f).coerceAtLeast(1f); clamp() }
                    Btn("Zoom in", "zin") { zoom = (zoom + .2f).coerceAtMost(3f); clamp() }
                    Btn("Reset", "zreset") { zoom = 1f; ox = 0f; oy = 0f }
                }
                T("${"%.1f".format(zoom)}×", 16, 700, look.tmut)
                Row(horizontalArrangement = Arrangement.spacedBy(22.u), verticalAlignment = Alignment.Bottom) {
                    listOf(120 to "Picker", 26 to "Top bar", 54 to "Widget").forEach { (s, t) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size((s + 8).u).clip(CircleShape).background(Color(p.c)), contentAlignment = Alignment.Center) { Cropped(img, zoom, ox, oy, s, view) }
                            T(t, 13, 600, look.tmut, Modifier.padding(top = 4.u))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                    Btn("Save", "csave", def = true, pri = true) {
                        ctl.scope.launch {
                            val names = withContext(Dispatchers.Default) {
                                val px = view / (cover * zoom)
                                val cx = b.width / 2f - ox / (cover * zoom); val cy = b.height / 2f - oy / (cover * zoom)
                                val left = (cx - px / 2).toInt().coerceIn(0, b.width - 1); val top = (cy - px / 2).toInt().coerceIn(0, b.height - 1)
                                val side = px.toInt().coerceAtMost(minOf(b.width - left, b.height - top)).coerceAtLeast(1)
                                val stamp = System.currentTimeMillis()
                                val shown = "$id-$stamp.bin"; putPicBytes(ctl, shown, webp(Bitmap.createScaledBitmap(Bitmap.createBitmap(b, left, top, side, side), 256, 256, true)))
                                val source = if (src.startsWith("sealed:")) src.removePrefix("sealed:") else "$id-src-$stamp.bin".also { putPicBytes(ctl, it, webp(b, 85)) }
                                shown to source
                            }
                            val old = p
                            ctl.setProfile(id) { it.copy(pic = names.first, picSrc = names.second, crop = "$zoom,$ox,$oy") }
                            ctl.pop(); ctl.tidyPics()
                            ctl.undoable("Picture saved for ${p.n}") { ctl.setProfile(id) { it.copy(pic = old.pic, picSrc = old.picSrc, crop = old.crop) } }
                        }
                    }
                    Btn("Cancel", "ccancel") { ctl.pop() }
                }
            }
        }
    }
}

