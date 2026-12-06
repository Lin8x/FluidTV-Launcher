package io.github.lin8x.fluidtv.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Icon packs in the common ADW / Nova format (appfilter.xml mapping components to drawables). */
object IconPacks {
    private val maps = HashMap<String, Map<String, String>>()

    fun installed(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        return listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")
            .flatMap { a -> runCatching { pm.queryIntentActivities(Intent(a), PackageManager.GET_META_DATA) }.getOrDefault(emptyList()) }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }

    private fun map(ctx: Context, pack: String): Map<String, String> = maps.getOrPut(pack) {
        val res = runCatching { ctx.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return@getOrPut emptyMap()
        val out = HashMap<String, String>()
        val parser: XmlPullParser? = runCatching<XmlPullParser> {
            val id = res.getIdentifier("appfilter", "xml", pack)
            if (id != 0) res.getXml(id) else XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "UTF-8") }
        }.getOrNull()
        if (parser != null) runCatching {
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                    val c = parser.getAttributeValue(null, "component"); val d = parser.getAttributeValue(null, "drawable")
                    if (c != null && d != null) out[c.removePrefix("ComponentInfo{").removeSuffix("}")] = d
                }
                ev = parser.next()
            }
        }
        out
    }

    fun icon(ctx: Context, pack: String, pkg: String, cls: String): Drawable? {
        val name = map(ctx, pack)["$pkg/$cls"] ?: map(ctx, pack).entries.firstOrNull { it.key.startsWith("$pkg/") }?.value ?: return null
        val res: Resources = runCatching { ctx.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return null
        val id = res.getIdentifier(name, "drawable", pack).takeIf { it != 0 } ?: return null
        @Suppress("DEPRECATION")
        return runCatching { res.getDrawable(id) }.getOrNull()
    }

    fun has(ctx: Context, pack: String, cn: ComponentName) = map(ctx, pack).containsKey(cn.flattenToString())
}
