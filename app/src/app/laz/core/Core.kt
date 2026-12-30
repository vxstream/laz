package app.laz.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File

val J = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false; isLenient = true; coerceInputValues = true }
val JPretty = Json(J) { prettyPrint = true }

@Serializable data class PingItem(
    val id: String, val config: JsonObject, val tag: String = "", val url: String = "",
    val candidates: List<JsonObject> = emptyList(),
)
@Serializable data class PingRequest(
    val items: List<PingItem>, val url: String, val fallback: String, val timeout: Int, val concurrency: Int,
    val rounds: Int = 2, val retries: Int = 0, val geo: Boolean = false, val speedSec: Int = 0, val speedUrl: String = "",
    val fallbacks: List<String> = emptyList(),
)
@Serializable data class PingEvent(
    val id: String, val t: String, val rtt: Int = 0, val full: Int = 0, val err: String = "",
    val loc: String = "", val ip: String = "", val mbps: Double = 0.0,
)
@Serializable data class FetchRequest(
    val op: String = "get", val url: String = "", val headers: Map<String, String> = emptyMap(), val timeout: Int = 12000,
    val via: String = "direct", val tag: String = "", val config: JsonObject? = null, val file: String = "",
)
@Serializable data class FetchResult(
    val ok: Boolean = false, val status: Int = 0, val headers: Map<String, String> = emptyMap(), val body: String = "",
    val err: String = "", val url: String = "", val ip: String = "", val loc: String = "", val ms: Int = 0,
)
@Serializable data class LogLine(val s: Long, val t: Long, val l: String, val m: String)

object Core {
    @Volatile var ready = false; private set
    var assets: File = File("."); private set

    fun load(assetDir: File, lib: String? = null) {
        if (ready) return
        if (lib != null) System.load(lib) else System.loadLibrary("laz")
        assets = assetDir
        Native.init(assetDir.absolutePath.toByteArray())
        ready = true
    }

    val version: String get() = if (ready) String(Native.version()) else "—"

    /** null — успех, иначе текст ошибки. */
    fun start(config: String, tunFd: Int): String? = String(Native.start(config.toByteArray(), tunFd)).ifEmpty { null }
    fun stop() = Native.stop()
    fun validate(config: String): String? = String(Native.validate(config.toByteArray())).ifEmpty { null }

    /** тег → (отдано, получено) */
    fun stats(): Map<String, List<Long>> = runCatching { J.decodeFromString<Map<String, List<Long>>>(String(Native.stats())) }.getOrDefault(emptyMap())
    fun logs(since: Long): List<LogLine> = if (!ready) emptyList() else runCatching { J.decodeFromString<List<LogLine>>(String(Native.logs(since))) }.getOrDefault(emptyList())

    private val codes = HashMap<String, Set<String>>()
    @Synchronized fun geoCodes(file: File): Set<String> = codes.getOrPut(file.absolutePath + file.lastModified()) {
        String(Native.geoCodes(file.absolutePath.toByteArray())).split(' ').filterTo(HashSet()) { it.isNotEmpty() }
    }

    fun ping(req: PingRequest): Flow<List<PingEvent>> = flow {
        val id = Native.pingOpen(J.encodeToString(PingRequest.serializer(), req).toByteArray())
        if (id == 0L) return@flow
        try {
            while (currentCoroutineContext().isActive) {
                val b = Native.pingNext(id) ?: break
                val ev = J.decodeFromString<List<PingEvent>>(String(b))
                if (ev.isNotEmpty()) emit(ev)
            }
        } finally { Native.pingClose(id) }
    }.flowOn(Dispatchers.IO)

    suspend fun fetch(req: FetchRequest): FetchResult = withContext(Dispatchers.IO) {
        runCatching { J.decodeFromString<FetchResult>(String(Native.fetch(J.encodeToString(FetchRequest.serializer(), req).toByteArray()))) }
            .getOrElse { FetchResult(err = it.message ?: "fetch failed") }
    }
}
