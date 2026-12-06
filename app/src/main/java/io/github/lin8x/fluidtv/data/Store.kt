package io.github.lin8x.fluidtv.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class Profile(
    val id: String, val n: String, val c: Long, val kind: String,
    val hidden: Boolean = false, val lock: Boolean = false, val s: JsonObject = EMPTY,
    /** Picture: "" (letter), "builtin:N", or a sealed file in files/avatars. picSrc and crop let it be re-cropped. */
    val pic: String = "", val picSrc: String = "", val crop: String = "",
)

@Serializable
data class AppState(
    val profiles: List<Profile> = emptyList(),
    val d: JsonObject = EMPTY,
    val onboarded: Boolean = false,
    val ver: Int = 1,
)

fun freshState(): AppState = AppState(
    profiles = defProfiles().map { Profile(it.id, it.n, it.c, it.kind, it.hidden, it.lock, it.s) },
    d = defD(),
)

/** Fills in any settings added since the state was saved. */
fun AppState.upgraded(): AppState {
    val seeds = defProfiles().associateBy { it.kind }
    return copy(
        d = d.mergeDefaults(defD()),
        profiles = profiles.map { p -> p.copy(s = p.s.mergeDefaults(seeds[p.kind]?.s ?: defS())) },
    )
}

/** The whole state as one JSON document, sealed with an Android Keystore key before it touches disk. */
private object SealedSerializer : Serializer<AppState> {
    override val defaultValue: AppState get() = freshState()
    override suspend fun readFrom(input: InputStream): AppState {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return freshState()
        return try {
            JSON.decodeFromString(AppState.serializer(), Crypto.openLocal(bytes).decodeToString())
        } catch (e: Exception) {
            throw CorruptionException("Could not open FluidTV state", e)
        }
    }
    override suspend fun writeTo(t: AppState, output: OutputStream) {
        output.write(Crypto.sealLocal(JSON.encodeToString(AppState.serializer(), t).encodeToByteArray()))
    }
}

class Store(ctx: Context) {
    private val file = File(ctx.filesDir, "fluidtv.state")
    private val ds: DataStore<AppState> = DataStoreFactory.create(
        serializer = SealedSerializer,
        corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { freshState() },
        produceFile = { file },
    )

    suspend fun load(): AppState = ds.data.first().upgraded()
    suspend fun save(s: AppState) { ds.updateData { s } }
    fun exists() = file.exists()
}
