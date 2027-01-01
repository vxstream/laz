package app.laz.data

import android.content.Context
import android.os.Build
import android.provider.Settings.Secure
import android.telephony.TelephonyManager
import android.util.AtomicFile
import app.laz.core.*
import app.laz.vpn.Engine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.Locale
import java.util.UUID

/** Единственный источник правды: серверы, подписки, настройки, результаты пинга. */
object Repo {
    lateinit var app: Context; private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    private val _pings = MutableStateFlow<Map<String, Ping>>(emptyMap())
    val pings: StateFlow<Map<String, Ping>> = _pings
    /** группы, которые сейчас обновляются */
    val busy = MutableStateFlow<Set<String>>(emptySet())
    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toast: SharedFlow<String> = _toast
    val here = MutableStateFlow(Where())

    data class Where(val ip: String = "", val iso: String = "")

    private lateinit var file: AtomicFile
    private lateinit var pingFile: AtomicFile
    private var loaded = false

    fun say(s: String) { _toast.tryEmit(s) }

    @Synchronized fun init(ctx: Context, lib: String? = null) {
        if (loaded) return
        app = ctx.applicationContext
        file = AtomicFile(File(app.filesDir, "laz.json")); pingFile = AtomicFile(File(app.filesDir, "ping.json"))
        runCatching { _data.value = J.decodeFromString(AppData.serializer(), file.readFully().decodeToString()) }
        runCatching { _pings.value = J.decodeFromString(MapSerializer(String.serializer(), Ping.serializer()), pingFile.readFully().decodeToString()).mapValues { (_, p) -> if (p.state == Ping.TEST) p.copy(state = Ping.NONE) else p } }
        if (_data.value.hwid.isEmpty()) _data.update { it.copy(hwid = makeHwid()) }
        if (_data.value.groups.none { it.isLocal }) _data.update { it.copy(groups = listOf(Group(LOCAL, "Мои серверы", autoUpdate = false)) + it.groups) }
        loaded = true
        scope.launch(Dispatchers.IO) { runCatching { unpackGeo(); Core.load(geoDir, lib) }.onFailure { say("Ядро не загрузилось: ${it.message}") }; coreReady.complete(Core.ready); refreshHome() }
        scope.launch(Dispatchers.IO) { _data.drop(1).collectLatest { delay(250); save(file, J.encodeToString(AppData.serializer(), it)) } }
        scope.launch(Dispatchers.IO) { _pings.drop(1).collectLatest { delay(900); save(pingFile, J.encodeToString(MapSerializer(String.serializer(), Ping.serializer()), it)) } }
    }

    val coreReady = CompletableDeferred<Boolean>()
    val geoDir get() = File(app.filesDir, "geo")

    private fun save(f: AtomicFile, s: String) { val o = f.startWrite(); runCatching { o.write(s.toByteArray()); f.finishWrite(o) }.onFailure { f.failWrite(o) } }

    private fun unpackGeo() {
        geoDir.mkdirs()
        val ver = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime.toString()
        val mark = File(geoDir, "ver")
        if (mark.exists() && (mark.readText() == ver || mark.readText() == "full")) return
        for (n in listOf("geosite.dat", "geoip.dat")) app.assets.open(n).use { i -> File(geoDir, n).outputStream().use { i.copyTo(it) } }
        mark.writeText(ver)
    }

    private fun makeHwid(): String {
        val a = runCatching { Secure.getString(app.contentResolver, Secure.ANDROID_ID) }.getOrNull() ?: UUID.randomUUID().toString()
        return UUID.nameUUIDFromBytes("laz:$a".toByteArray()).toString()
    }

    fun edit(f: (AppData) -> AppData) = _data.update(f)
    fun settings(f: (Settings) -> Settings) = _data.update { it.copy(settings = f(it.settings)) }
    fun select(id: String) = _data.update { it.copy(selected = id) }
    fun patchGroup(id: String, f: (Group) -> Group) = _data.update { d -> d.copy(groups = d.groups.map { if (it.id == id) f(it) else it }) }

    // ── импорт ───────────────────────────────────────────────────────────
    /** Возвращает true, если что-то добавили. */
    fun import(raw: String): Boolean = when (val r = Sub.classify(raw)) {
        is Sub.Import.Bad -> { say(r.why); false }
        is Sub.Import.Url -> { addSub(r.url, r.name, r.fallback); true }
        is Sub.Import.Servers -> { addLocal(r.list, r.skipped); true }
        is Sub.Import.Routing -> {
            val g = _data.value.current?.group ?: LOCAL
            patchGroup(g) { it.copy(routing = r.routing) }; say("Маршруты «${r.routing.Name.ifEmpty { "без имени" }}» добавлены"); true
        }
    }

    private fun addLocal(list: List<Server>, skipped: Int) {
        val have = _data.value.servers.filter { it.group == LOCAL }.map { it.id }.toSet()
        val fresh = list.filter { it.id !in have }
        if (fresh.isEmpty()) { say("Эти серверы уже добавлены"); return }
        _data.update { d -> d.copy(servers = d.servers + fresh, selected = if (d.servers.isEmpty()) fresh[0].id else d.selected, groups = d.groups.map { if (it.isLocal) it.copy(collapsed = false) else it }) }
        say(if (fresh.size == 1) "Сервер добавлен" else "Добавлено: ${fresh.size} ${plural(fresh.size, "сервер", "сервера", "серверов")}" + if (skipped > 0) ", пропущено: $skipped" else "")
        ping(fresh.map { it.id })
    }

    fun addSub(url: String, name: String, fallback: String = "") {
        _data.value.groups.firstOrNull { it.url == url }?.let { g -> say("Подписка уже есть, обновляю"); updateSub(g.id); return }
        val g = Group(id = sid("g", url), name = name, url = url, fallbackUrl = fallback)
        _data.update { it.copy(groups = it.groups + g) }
        updateSub(g.id, first = true)
    }

    fun removeGroup(id: String) = _data.update { d ->
        val rest = d.servers.filter { it.group != id }
        d.copy(groups = d.groups.filter { it.id != id || it.isLocal }, servers = rest, selected = if (rest.any { it.id == d.selected }) d.selected else rest.firstOrNull()?.id.orEmpty())
    }

    fun removeServers(ids: Set<String>) = _data.update { d ->
        val rest = d.servers.filter { it.id !in ids }
        d.copy(servers = rest, selected = if (d.selected in ids) rest.firstOrNull()?.id.orEmpty() else d.selected)
    }

    fun star(id: String) = _data.update { d -> d.copy(servers = d.servers.map { if (it.id == id) it.copy(starred = !it.starred) else it }) }
    fun rename(id: String, name: String) = _data.update { d -> d.copy(servers = d.servers.map { if (it.id == id) it.copy(name = name, country = Countries.detect(name, it.host)) else it }) }
    fun copyToLocal(s: Server) { addLocal(listOf(s.copy(id = sid(LOCAL, s.link.ifEmpty { s.outbound }), group = LOCAL, starred = false)), 0) }

    // ── подписки ─────────────────────────────────────────────────────────
    private fun headers(s: Settings, g: Group, ua: String? = null): Map<String, String> = buildMap {
        fun set(name: String, value: String) {
            keys.firstOrNull { it.equals(name, ignoreCase = true) }?.let { remove(it) }
            put(name, value)
        }
        set("User-Agent", ua ?: g.userAgent.ifEmpty { userAgent(s.ua) })
        set("Accept", "*/*"); set("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.7")
        if (s.hwid) { set("X-Hwid", _data.value.hwid); set("X-Device-Os", "Android"); set("X-Ver-Os", Build.VERSION.RELEASE ?: ""); set("X-Device-Model", "${Build.MANUFACTURER} ${Build.MODEL}") }
        g.headers.forEach { (name, value) -> set(name, value) }
    }

    fun parseCustomHeaders(raw: String): Map<String, String>? {
        val result = linkedMapOf<String, String>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val split = line.indexOf(':')
            if (split <= 0) return null
            val name = line.substring(0, split).trim()
            val value = line.substring(split + 1).trim()
            if (!HEADER_NAME.matches(name) || value.any { it == '\r' || it == '\n' || it.code < 0x20 && it != '\t' || it.code == 0x7f }) return null
            result.keys.firstOrNull { it.equals(name, ignoreCase = true) }?.let { result.remove(it) }
            result[name] = value
        }
        return result
    }

    private val HEADER_NAME = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    fun userAgent(k: String) = when (k) { "laz" -> "Laz/$VERSION (Android; Xray)"; "v2rayng" -> "v2rayNG/1.10.5"; "happ" -> "Happ/4.5.6"; "hiddify" -> "HiddifyNext/2.5.7 (android) like ClashMeta v2ray sing-box"; else -> k }

    fun updateSub(id: String, first: Boolean = false, quiet: Boolean = false) = scope.launch { refreshSub(id, first, quiet) }

    suspend fun refreshSub(id: String, first: Boolean = false, quiet: Boolean = false): Boolean {
        val g = _data.value.group(id) ?: return false
        if (g.url.isEmpty() || id in busy.value) return false
        coreReady.await()
        busy.update { it + id }
        try {
            val s = _data.value.settings
            var last = "нет ответа"
            // по очереди: напрямую → через живой сервер; на каждом шаге сперва основной адрес, потом запасной
            suspend fun load(ua: String?): Pair<FetchResult, SubResult>? {
                val h = headers(s, g, ua); val urls = listOf(g.url, g.fallbackUrl).filter { it.isNotEmpty() }
                val routes = buildList<(String) -> FetchRequest> {
                    add { FetchRequest(url = it, headers = h, timeout = 9000) }
                    if (Engine.isOn) add { FetchRequest(url = it, headers = h, via = "core", tag = _data.value.current?.let(Config::proxyTag).orEmpty(), timeout = 15000) }
                    else best(null)?.let { b -> val c = Config.ping(b, s, _data.value.group(b.group)); add { FetchRequest(url = it, headers = h, via = "config", config = c, timeout = 15000) } }
                }
                for (r in routes) for (u in urls) {
                    val f = Core.fetch(r(u))
                    if (f.ok) return f to Sub.parse(f.body, f.headers, id)
                    last = human(f.err)
                    if (urls.size == 1 && f.status in listOf(401, 403, 404, 410)) return null
                }
                return null
            }
            var got = load(null)
            // панель отдала clash/html под наш User-Agent — просим в понятном формате
            if (got != null && got.second.servers.isEmpty()) for (ua in listOf("v2rayng", "happ")) { val n = load(userAgent(ua)); if (n != null && n.second.servers.isNotEmpty()) { got = n; break } }
            val res = got?.second
            val reg = if (res != null) Registry.match(Registry.load(), g) else null
            fun withReg(x: Group) = x.copy(brand = Sub.normalizeColor(reg?.color).orEmpty(), featured = reg != null, logo = x.logo.ifEmpty { reg?.logo.orEmpty() })
            if (res == null || res.servers.isEmpty()) {
                val why = if (res == null) last else "в ответе нет серверов" + if (res.skipped > 0) " для Xray (${res.skipped} не поддерживается)" else ""
                patchGroup(id) { (if (res != null) withReg(Sub.apply(it, res, it.url, it.updatedAt)) else it).copy(error = why) }
                if (!quiet) say("${g.title}: $why")
                return false
            }
            _data.update { d ->
                val old = d.servers.filter { it.group == id }.associateBy { it.id }
                val fresh = res.servers.map { n -> old[n.id]?.let { n.copy(starred = it.starred) } ?: n }
                val at = d.servers.indexOfFirst { it.group == id }.let { if (it < 0) d.servers.size else it }
                val rest = d.servers.filter { it.group != id }
                val merged = rest.toMutableList().apply { addAll(at.coerceAtMost(size), fresh) }
                val sel = when {
                    merged.any { it.id == d.selected } -> d.selected
                    d.selected.isEmpty() -> fresh.first().id
                    else -> old[d.selected]?.let { o -> fresh.firstOrNull { it.name == o.name } ?: fresh.first() }?.id ?: merged.first().id
                }
                d.copy(servers = merged, selected = sel, groups = d.groups.map { if (it.id == id) withReg(Sub.apply(it, res, got!!.first.url, System.currentTimeMillis())) else it })
            }
            val ng = _data.value.group(id)
            if (first) say("${ng?.title}: ${res.servers.size} ${plural(res.servers.size, "сервер", "сервера", "серверов")}") else if (!quiet) say("${ng?.title}: обновлено")
            ng?.routing?.let { r -> if (s.provider && (r.Geoipurl.isNotEmpty() || r.Geositeurl.isNotEmpty()) && needsGeo(r)) downloadGeo(r.Geositeurl, r.Geoipurl, quiet = true) }
            if (first || s.pingOnOpen) ping(_data.value.servers.filter { it.group == id }.map { it.id })
            return true
        } finally { busy.update { it - id } }
    }

    fun updateAll(quiet: Boolean = false) = _data.value.groups.filter { it.url.isNotEmpty() }.forEach { updateSub(it.id, quiet = quiet) }

    /** Просроченные по profile-update-interval (или по общей настройке). */
    fun due(now: Long = System.currentTimeMillis()): List<Group> {
        val s = _data.value.settings
        return _data.value.groups.filter { it.url.isNotEmpty() && it.autoUpdate && s.subAuto && now - it.updatedAt > (if (it.updateHours > 0) it.updateHours else s.subHours) * 3_600_000L }
    }

    private fun needsGeo(r: HappRouting): Boolean {
        val si = Core.geoCodes(File(geoDir, "geosite.dat")); val ip = Core.geoCodes(File(geoDir, "geoip.dat"))
        return (r.DirectSites + r.ProxySites + r.BlockSites).any { it.startsWith("geosite:") && it.substring(8).substringBefore('@').lowercase() !in si } ||
            (r.DirectIp + r.ProxyIp + r.BlockIp).any { it.startsWith("geoip:") && it.substring(6).lowercase() !in ip }
    }

    val geoBusy = MutableStateFlow(false)
    suspend fun downloadGeo(site: String = GEOSITE, ip: String = GEOIP, quiet: Boolean = false): Boolean {
        if (geoBusy.value) return false
        geoBusy.value = true
        try {
            for ((u, n) in listOf(site to "geosite.dat", ip to "geoip.dat")) if (u.isNotEmpty()) {
                val via = if (Engine.isOn) "core" else "direct"
                var r = Core.fetch(FetchRequest(op = "file", url = u, file = File(geoDir, n).absolutePath, timeout = 180_000, via = via, tag = if (via == "core") _data.value.current?.let(Config::proxyTag).orEmpty() else ""))
                if (!r.ok && via == "direct") best(null)?.let { b -> r = Core.fetch(FetchRequest(op = "file", url = u, file = File(geoDir, n).absolutePath, timeout = 180_000, via = "config", config = Config.ping(b, _data.value.settings, null))) }
                if (!r.ok) { if (!quiet) say("Не удалось скачать $n: ${human(r.err)}"); return false }
            }
            File(geoDir, "ver").writeText("full")
            if (!quiet) say("Базы маршрутов обновлены")
            return true
        } finally { geoBusy.value = false }
    }

    // ── пинг ─────────────────────────────────────────────────────────────
    private val jobs = HashMap<String, Job>()

    fun ping(ids: Collection<String>): Job {
        val job = scope.launch { pingNow(ids) }
        return job
    }
    fun pingGroup(id: String) = ping(_data.value.servers.filter { it.group == id }.map { it.id })
    fun pingAll() = ping(_data.value.servers.map { it.id })
    fun stopPing() { synchronized(jobs) { jobs.values.toSet().forEach { it.cancel() }; jobs.clear() }; _pings.update { m -> m.mapValues { (_, p) -> if (p.state == Ping.TEST) p.copy(state = Ping.NONE) else p } } }

    suspend fun pingNow(ids: Collection<String>, geo: Boolean = _data.value.settings.geo) {
        if (!coreReady.await()) return
        val d = _data.value; val s = d.settings
        val list = d.servers.filter { it.id in ids && _pings.value[it.id]?.state != Ping.TEST }
        if (list.isEmpty()) return
        val items = list.mapNotNull { sv -> runCatching {
            val g = d.group(sv.group)
            val candidates = Config.pingCandidates(sv, s, g)
            PingItem(sv.id, candidates.first(), url = if (s.provider) g?.pingUrl.orEmpty() else "", candidates = candidates.drop(1))
        }.getOrNull() }
        val me = currentCoroutineContext()[Job]!!
        synchronized(jobs) { list.forEach { jobs[it.id] = me } }
        _pings.update { m -> m + list.associate { it.id to (m[it.id] ?: Ping()).copy(state = Ping.TEST, err = "") } }
        try {
            val primaryUrls = items.mapNotNull { it.url.takeIf(String::isNotEmpty) }.toSet() + s.pingUrl
            val fallbacks = PING_URLS.filterNot { it in primaryUrls }
            Core.ping(PingRequest(items, s.pingUrl, fallbacks.firstOrNull().orEmpty(), s.pingTimeout, s.pingConc, retries = fallbacks.size, geo = geo, fallbacks = fallbacks)).collect { ev -> absorb(ev) }
        } finally {
            synchronized(jobs) { list.forEach { if (jobs[it.id] === me) jobs.remove(it.id) } }
            val set = list.map { it.id }.toSet()
            _pings.update { m -> m.mapValues { (k, p) -> if (k in set && p.state == Ping.TEST) p.copy(state = Ping.NONE) else p } }
        }
    }

    private fun absorb(ev: List<PingEvent>) = _pings.update { m ->
        val n = HashMap(m); val now = System.currentTimeMillis()
        for (e in ev) { val p = n[e.id] ?: Ping()
            n[e.id] = when (e.t) {
                "ok" -> p.copy(state = Ping.OK, rtt = e.rtt, full = e.full, err = "", at = now)
                "fail" -> p.copy(state = Ping.DEAD, err = human(e.err), at = now, rtt = 0, full = 0)
                "geo" -> p.copy(loc = e.loc, ip = e.ip)
                "speed", "speedEnd" -> p.copy(mbps = e.mbps)
                else -> p
            } }
        n
    }

    val speeding = MutableStateFlow("")
    fun speed(id: String) = scope.launch {
        val d = _data.value; val sv = d.servers.firstOrNull { it.id == id } ?: return@launch
        if (speeding.value.isNotEmpty() || !coreReady.await()) return@launch
        speeding.value = id
        try {
            val candidates = Config.pingCandidates(sv, d.settings, d.group(sv.group))
            Core.ping(PingRequest(listOf(PingItem(id, candidates.first(), candidates = candidates.drop(1))), d.settings.pingUrl, "", 6000, 1, geo = true, speedSec = 6, speedUrl = "https://speed.cloudflare.com/__down?bytes=50000000")).collect { absorb(it) }
        }
        finally { speeding.value = "" }
    }

    /** Лучший живой сервер (в группе или вообще). */
    fun best(group: String?, except: Set<String> = emptySet()): Server? {
        val p = _pings.value
        return _data.value.servers.filter { (group == null || it.group == group) && it.id !in except && p[it.id]?.state == Ping.OK }.minByOrNull { p[it.id]!!.rtt }
    }

    // ── страна ───────────────────────────────────────────────────────────
    private var homeAt = 0L
    /** Где человек на самом деле (мимо туннеля): сначала сеть оператора — мгновенно и офлайн, затем уточняем по IP. */
    suspend fun refreshHome(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - homeAt < 600_000) return
        homeAt = now
        val tm = app.getSystemService(TelephonyManager::class.java)
        val net = runCatching { tm?.networkCountryIso }.getOrNull().orEmpty().uppercase(Locale.ROOT)
        if (net.length == 2 && _data.value.home != net) _data.update { it.copy(home = net) }
        if (!Core.ready) return
        val r = Core.fetch(FetchRequest(op = "whoami", timeout = 9000))
        if (r.ok) { here.value = Where(r.ip, r.loc); if (net.length != 2) _data.update { it.copy(home = r.loc) } }
        else homeAt = now - 540_000
    }

    fun human(e: String): String = when {
        e.isEmpty() -> "нет ответа"
        e == "timeout" || "deadline" in e || "i/o timeout" in e || "timed out" in e -> "время вышло"
        "no such host" in e || "lookup" in e -> "адрес не найден"
        "refused" in e -> "сервер отказал в соединении"
        "network is unreachable" in e || "no route" in e -> "нет сети"
        "certificate" in e || "x509" in e || "peer cert" in e -> "проблема с сертификатом"
        "authentication" in e || "auth failed" in e -> "неверный пароль или ключ"
        "reset by peer" in e || "EOF" in e || "closed" in e -> "соединение оборвано"
        e.startsWith("HTTP HTTP") -> e.substring(5)
        e.startsWith("HTTP 404") -> "подписка не найдена (404)"
        e.startsWith("HTTP 403") || e.startsWith("HTTP 401") -> "доступ запрещён (${e.substring(5, 8)})"
        e.startsWith("HTTP ") -> "сервер ответил ${e.substring(5).take(3)}"
        else -> e.take(120)
    }

    fun plural(n: Int, a: String, b: String, c: String): String { val x = n % 100; return if (x in 11..14) c else when (x % 10) { 1 -> a; 2, 3, 4 -> b; else -> c } }

    const val VERSION = "1.9.2"
    const val GEOSITE = "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geosite.dat"
    const val GEOIP = "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geoip.dat"
}
