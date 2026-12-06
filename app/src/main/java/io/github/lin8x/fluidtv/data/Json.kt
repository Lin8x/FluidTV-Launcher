package io.github.lin8x.fluidtv.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Settings live in small JSON trees, addressed by dotted paths like "e.shadow" or "pb.style".
 * That mirrors the mockup's settings keys one to one, makes presets and per-row resets trivial,
 * and gives sync a natural unit of change: "set this path to this value".
 */

val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }
val EMPTY = JsonObject(emptyMap())

fun JsonElement?.s(def: String = ""): String = (this as? JsonPrimitive)?.contentOrNull ?: def
fun JsonElement?.sOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
fun JsonElement?.i(def: Int = 0): Int = (this as? JsonPrimitive)?.let {
    it.intOrNull ?: it.booleanOrNull?.let { b -> if (b) 1 else 0 } ?: it.doubleOrNull?.toInt()
} ?: def
fun JsonElement?.l(def: Long = 0): Long = (this as? JsonPrimitive)?.longOrNull ?: def
fun JsonElement?.b(): Boolean = (this as? JsonPrimitive)?.let { p ->
    p.booleanOrNull ?: p.intOrNull?.let { it != 0 } ?: (p.contentOrNull?.let { it.isNotEmpty() && it != "0" && it != "false" })
} ?: false
fun JsonElement?.arr(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())
fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: EMPTY
fun JsonElement?.strs(): List<String> = arr().map { it.s() }

fun JsonObject.at(path: String): JsonElement? = at(path.split('.'))
fun JsonObject.at(keys: List<String>): JsonElement? =
    keys.fold(this as JsonElement?) { a, k -> (a as? JsonObject)?.get(k) }

fun JsonObject.with(path: String, v: JsonElement): JsonObject = with(path.split('.'), v)
fun JsonObject.with(keys: List<String>, v: JsonElement?): JsonObject {
    val k = keys.first()
    if (keys.size == 1) return JsonObject(if (v == null) this - k else this + (k to v))
    val child = this[k] as? JsonObject ?: EMPTY
    return JsonObject(this + (k to child.with(keys.drop(1), v)))
}

/** Adds every key from [def] that is missing here, recursing into objects. Stored values win. */
fun JsonObject.mergeDefaults(def: JsonObject): JsonObject {
    val out = LinkedHashMap<String, JsonElement>(def.size + size)
    def.forEach { (k, dv) ->
        val mine = this[k]
        out[k] = when {
            mine == null -> dv
            mine is JsonObject && dv is JsonObject && !OPEN_MAPS.contains(k) -> mine.mergeDefaults(dv)
            else -> mine
        }
    }
    forEach { (k, v) -> if (k !in out) out[k] = v }
    return JsonObject(out)
}

/** Objects whose keys are user data (app ids, places), not schema; never merged with defaults. */
private val OPEN_MAPS = setOf("ov", "netBlock", "ob")

fun js(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to js(x) })
    is Iterable<*> -> JsonArray(v.map { js(it) })
    is Array<*> -> JsonArray(v.map { js(it) })
    else -> JsonPrimitive(v.toString())
}

fun jo(vararg p: Pair<String, Any?>): JsonObject = JsonObject(p.associate { (k, v) -> k to js(v) })
fun ja(vararg v: Any?): JsonArray = JsonArray(v.map { js(it) })
