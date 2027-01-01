package app.laz.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import app.laz.core.J
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Serializable data class GhAsset(val name: String = "", val browser_download_url: String = "", val size: Long = 0)
@Serializable data class GhRelease(val tag_name: String = "", val name: String = "", val body: String = "", val html_url: String = "", val assets: List<GhAsset> = emptyList())

data class UpdateInfo(val version: String, val notes: String, val url: String, val size: Long, val page: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Ready(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Int) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val info: UpdateInfo, val why: String) : UpdateState
}

/** Обновление по воздуху через GitHub Releases: необязательное, с описанием того, что нового. */
object Updates {
    const val REPO = "vxstream/laz"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var checkedAt = 0L

    fun compare(a: String, b: String): Int {
        fun parts(s: String) = s.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 }); if (d != 0) return d }
        return 0
    }

    suspend fun check(manual: Boolean = false) {
        if (!manual && System.currentTimeMillis() - checkedAt < 600_000L) return
        checkedAt = System.currentTimeMillis()
        val raw = withContext(Dispatchers.IO) { runCatching {
            val c = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000; readTimeout = 7000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Laz/${Repo.VERSION}")
            }
            try { if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null } finally { c.disconnect() }
        }.getOrNull() }
        val rel = raw?.let { runCatching { J.decodeFromString(GhRelease.serializer(), it) }.getOrNull() }
        val ver = rel?.tag_name.orEmpty().trim().removePrefix("v").ifEmpty { rel?.name.orEmpty().trim().removePrefix("v") }
        val apk = rel?.assets?.firstOrNull { it.name.endsWith(".apk", true) }
        val info = if (rel != null && ver.isNotEmpty() && apk != null && compare(ver, Repo.VERSION) > 0) UpdateInfo(ver, rel.body.trim(), apk.browser_download_url, apk.size, rel.html_url) else null
        if (info != null) _state.value = UpdateState.Ready(info)
        else if (manual) Repo.say(if (rel == null) "Не удалось проверить обновления" else "У вас последняя версия — ${Repo.VERSION}")
    }

    suspend fun download(info: UpdateInfo) {
        _state.value = UpdateState.Downloading(info, 0)
        val f = withContext(Dispatchers.IO) { runCatching {
            val dir = File(Repo.app.cacheDir, "updates").apply { mkdirs() }
            val out = File(dir, "Laz-${info.version}.apk")
            val c = (URL(info.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 30000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Laz/${Repo.VERSION}")
            }
            try {
                if (c.responseCode != 200) return@runCatching null
                val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
                c.inputStream.use { i -> out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var got = 0L; var last = 0
                    while (true) {
                        val n = i.read(buf); if (n < 0) break
                        o.write(buf, 0, n); got += n
                        val p = if (total > 0) ((got * 100) / total).toInt() else 0
                        if (p >= last + 2) { last = p; _state.value = UpdateState.Downloading(info, p) }
                    }
                } }
                out
            } finally { c.disconnect() }
        }.getOrNull() }
        if (f != null && f.length() > 100_000) { _state.value = UpdateState.ReadyToInstall(info, f); install(Repo.app, f) }
        else _state.value = UpdateState.Failed(info, "Не получилось скачать обновление")
    }

    fun install(ctx: Context, apk: File) {
        runCatching {
            if (!ctx.packageManager.canRequestPackageInstalls()) {
                val packageUri = Uri.parse("package:" + ctx.packageName)
                val settings = listOf(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
                )
                val opened = settings.any { intent ->
                    runCatching {
                        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                }
                Repo.say(if (opened) "Разрешите установку обновлений в системных настройках и нажмите «Установить» ещё раз" else "На этом устройстве нет настроек установки из неизвестных источников")
                return
            }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Repo.say("Не удалось открыть установщик") }
    }

    fun dismiss() { _state.value = UpdateState.Idle }
}
