package app.laz.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.service.quicksettings.TileService
import app.laz.MainActivity
import app.laz.R
import app.laz.core.Core
import app.laz.core.FetchRequest
import app.laz.data.*
import app.laz.ui.bytes
import app.laz.ui.speed
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress

@OptIn(FlowPreview::class)
class LazVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gate = Mutex()
    private var tun: ParcelFileDescriptor? = null
    private var main: Job? = null
    private var loops: Job? = null
    private var tag = ""
    private var net: Network? = null
    @Volatile private var online = true
    private var screenOn = true
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    // Наше приложение само вне туннеля, поэтому «сеть по умолчанию» здесь — настоящая (Wi-Fi/LTE), а не VPN.
    private val watcher = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            val was = net; net = n; online = true
            Engine.state.value.let { if (it.note == NO_NET) set(Phase.On) }
            setUnderlyingNetworks(arrayOf(n))
            if (was != null && was != n && Repo.data.value.settings.netSwitch && Engine.state.value.phase == Phase.On) hop()
        }
        override fun onLost(n: Network) { if (n == net) { online = false; Engine.state.value.let { if (it.phase == Phase.On) set(Phase.On, NO_NET, warn = true) } } }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { screenOn = i?.action == Intent.ACTION_SCREEN_ON; if (screenOn) notifyNow() }
    }

    /** Поставили Ozon при включённом VPN — выводим его из туннеля сразу. */
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val p = i?.data?.schemeSpecificPart ?: return
            if (!i.getBooleanExtra(Intent.EXTRA_REPLACING, false) && Engine.isOn && p in Apps.bypassed(this@LazVpnService, Repo.data.value)) connect(keepTun = false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }, Context.RECEIVER_EXPORTED)
            registerReceiver(packages, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
            registerReceiver(packages, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") })
        }
        watchSettings()
        nm.createNotificationChannel(NotificationChannel(CH, "Состояние VPN", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        when (i?.action) {
            STOP -> { shutdown(); return START_NOT_STICKY }
            PAUSE -> { pause(); return START_STICKY }
            RESUME -> { foreground(); connect(keepTun = false) }
            SWAP -> if (Engine.active) connect(keepTun = true) else stopSelf()
            else -> { foreground(); if (!Engine.active || tun == null) connect(keepTun = false) } // START, always-on и перезапуск системой
        }
        return START_STICKY
    }

    override fun onRevoke() = shutdown()
    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }; runCatching { unregisterReceiver(packages) }
        if (Engine.active) shutdown(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun set(p: Phase, note: String = "", warn: Boolean = false, server: String = Engine.state.value.server) {
        val was = Engine.state.value
        val since = when { p == Phase.On && was.since == 0L -> System.currentTimeMillis(); p == Phase.Off || p == Phase.Failed || was.phase == Phase.Paused || p == Phase.Connecting && tun == null -> 0L; else -> was.since }
        Engine.state.value = VpnState(p, since, server, note, warn)
        notifyNow()
        runCatching { TileService.requestListeningState(this, android.content.ComponentName(this, LazTile::class.java)) }
    }

    /** Пауза для приложений, которые высматривают VPN в системе: туннеля нет совсем, через 5 минут вернёмся сами. */
    private fun pause() {
        if (!Engine.active) return
        main?.cancel(); teardown()
        Engine.exit.value = Repo.Where()
        Engine.state.value = VpnState(Phase.Paused, System.currentTimeMillis() + PAUSE_MS, Engine.state.value.server)
        notifyNow()
        main = scope.launch { delay(PAUSE_MS); connect(keepTun = false) }
    }

    /** Настройки применяются сразу: одни требуют новый TUN, другим хватает перезапуска ядра. */
    private fun watchSettings() {
        scope.launch { Repo.data.map { d -> val s = d.settings; listOf(s.appsMode, s.autoRu, s.bypass, s.only, s.ruKeep, s.ipv6, s.mtu, s.lan, if (s.appsMode == 1) s.region else "") }.distinctUntilChanged().drop(1).debounce(900).collect { if (Engine.isOn) connect(keepTun = false) } }
        scope.launch { Repo.data.map { d -> val s = d.settings; listOf(s.routing, s.region, s.ads, s.directSites, s.proxySites, s.blockSites, s.provider, s.dnsRemote, s.dnsDirect, s.blockQuic, s.sniffRemote, s.fragment, s.fragLen, s.fragDelay, s.mux, s.hyUp, s.hyDown, s.strictTls) }.distinctUntilChanged().drop(1).debounce(900).collect { if (Engine.isOn) connect(keepTun = true) } }
        scope.launch { Repo.data.map { it.settings.failover }.distinctUntilChanged().drop(1).collect { if (Engine.state.value.phase == Phase.On) startLoops() } }
    }

    // ── подключение ──────────────────────────────────────────────────────
    private fun connect(keepTun: Boolean) {
        main?.cancel(); loops?.cancel()
        main = scope.launch { gate.withLock { runCatching { bringUp(keepTun) }.onFailure { if (it is CancellationException) throw it; fail(it.message ?: "Не удалось подключиться") } } }
    }

    private suspend fun bringUp(keepTun: Boolean) {
        if (tun == null) set(Phase.Connecting) else set(Phase.Reconnecting)
        if (!Repo.coreReady.await()) return fail("Ядро не загрузилось: эта сборка не подходит вашему процессору")
        val s = Repo.data.value.settings
        if (Repo.data.value.current == null) return fail("Сначала добавьте сервер или подписку")
        if (s.autoBest && tun == null) pickBest(s)
        if (!keepTun || tun == null) {
            val old = tun
            tun = establish() ?: return fail("Android не выдал разрешение на VPN")
            runCatching { old?.close() }
        }
        if (net == null) runCatching { cm.registerDefaultNetworkCallback(watcher) }

        val tried = LinkedHashSet<String>()
        while (true) {
            val d = Repo.data.value; val sv = d.current ?: return fail("Список серверов пуст")
            tried += sv.id
            set(if (Engine.state.value.since > 0) Phase.Reconnecting else Phase.Connecting, Engine.state.value.note, server = sv.id)
            var err = launchCore(sv, d)
            // сервер молчит 2 секунды — уже ищем замену, не дожидаясь приговора
            val scout = if (s.failover && err == null && Repo.best(sv.group, tried) == null) scope.launch { delay(2000); Repo.pingNow(d.servers.filter { it.group == sv.group && it.id !in tried }.map { it.id }, geo = false) } else null
            var alive = err == null && (probe(5000) || run { delay(250); probe(2500) })
            // План Б: первый пакет TLS узнаёт фильтр — дробим его и пробуем тот же сервер ещё раз
            if (!alive && err == null && s.fragment == 0 && sv.security in listOf("tls", "reality") && sv.proto != "hysteria2") { err = launchCore(sv, d, chop = true); alive = err == null && probe(4500) }
            if (alive) { scout?.cancel(); break }
            scout?.let { withTimeoutOrNull(6000) { it.join() } }
            val why = err?.let { Repo.human(it) } ?: "не отвечает"
            if (!s.failover || tried.size >= 5) {
                if (err != null) return fail("${short(sv)}: $why")
                set(Phase.On, "Сервер не отвечает", warn = true); startLoops(); return
            }
            val next = nextServer(sv, tried)
            if (next == null) {
                if (err != null) return fail("${short(sv)}: $why")
                set(Phase.On, "Сервер не отвечает, запасных нет", warn = true); startLoops(); return
            }
            set(Engine.state.value.phase, "${short(sv)} $why, пробую ${short(next)}")
            Repo.select(next.id)
        }
        set(Phase.On, server = Repo.data.value.current?.id.orEmpty())
        startLoops()
    }

    private fun short(s: Server) = Countries.stripFlag(s.name).take(24)

    private suspend fun launchCore(sv: Server, d: AppData, chop: Boolean = false): String? = withContext(Dispatchers.IO) {
        tag = Config.proxyTag(sv)
        Core.start(Config.run(sv, if (chop) d.copy(settings = d.settings.copy(fragment = 1)) else d, geo = Repo.geoDir), tun?.fd ?: -1)
    }

    private suspend fun pickBest(s: Settings) {
        val d = Repo.data.value; val g = d.current?.group ?: return
        val ids = d.servers.filter { it.group == g }.map { it.id }
        // свежие замеры (до 3 минут) не повторяем
        val fresh = ids.count { System.currentTimeMillis() - (Repo.pings.value[it]?.at ?: 0) < 180_000 }
        if (fresh < ids.size / 2 + 1) { set(Phase.Connecting, "Ищу самый быстрый сервер"); withTimeoutOrNull(9000) { Repo.pingNow(ids, geo = false) } }
        Repo.best(g)?.let { Repo.select(it.id) }
    }

    private suspend fun nextServer(cur: Server, tried: Set<String>): Server? {
        Repo.best(cur.group, tried)?.let { return it }
        val ids = Repo.data.value.servers.filter { it.group == cur.group && it.id !in tried }.map { it.id }
        if (ids.isNotEmpty()) withTimeoutOrNull(9000) { Repo.pingNow(ids, geo = false) }
        return Repo.best(cur.group, tried) ?: Repo.best(null, tried)
    }

    private fun establish(): ParcelFileDescriptor? {
        val d = Repo.data.value; val s = d.settings
        val b = Builder().setSession("Лаз").setMtu(s.mtu.coerceIn(1280, 9000))
            .addAddress("172.19.0.1", 30).addDnsServer("172.19.0.2")
        if (s.ipv6) { b.addAddress("fdfe:dcba:9876::1", 126); b.addRoute("::", 0) }
        if (s.lan) {
            val lan = listOf("10.0.0.0" to 8, "172.16.0.0" to 12, "192.168.0.0" to 16, "169.254.0.0" to 16, "224.0.0.0" to 4, "255.255.255.255" to 32)
            if (Build.VERSION.SDK_INT >= 33) {
                b.addRoute("0.0.0.0", 0); lan.forEach { (a, l) -> b.excludeRoute(IpPrefix(InetAddress.getByName(a), l)) }
                if (s.ipv6) for ((a, l) in listOf("fc00::" to 7, "fe80::" to 10, "ff00::" to 8)) b.excludeRoute(IpPrefix(InetAddress.getByName(a), l))
            } else Config.complement(lan.map { (a, l) -> InetAddress.getByName(a).address.fold(0L) { x, y -> x shl 8 or (y.toLong() and 255) } to l })
                .forEach { (n, l) -> b.addRoute(listOf(24, 16, 8, 0).joinToString(".") { (n shr it and 255).toString() }, l) }
            b.addRoute("172.19.0.0", 30) // виртуальный DNS живёт внутри туннеля
        } else b.addRoute("0.0.0.0", 0)
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)

        // Приложения. Себя всегда держим снаружи: пинг, подписки и само ядро ходят мимо TUN.
        if (s.appsMode == 2 && s.only.isNotEmpty()) (s.only - packageName).forEach { runCatching { b.addAllowedApplication(it) } }
        else (Apps.bypassed(this, d) + packageName).forEach { runCatching { b.addDisallowedApplication(it) } }

        b.setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        return b.establish()
    }

    /** Настоящая проверка: HTTP через сам прокси, а не «порт открыт». */
    private suspend fun probe(ms: Int): Boolean {
        // два адреса наперегонки: засчитываем первый успех и не ждём отстающего
        val win = CompletableDeferred<Boolean>()
        val runs = listOf(PING_URLS[0], PING_URLS[2]).map { u -> scope.launch { if (Core.fetch(FetchRequest(op = "probe", url = u, via = "core", tag = tag, timeout = ms)).ok) win.complete(true) } }
        scope.launch { runs.joinAll(); win.complete(false) }
        return win.await()
    }

    // ── фоновые циклы ────────────────────────────────────────────────────
    private fun startLoops() {
        loops?.cancel()
        loops = scope.launch {
            launch { whereAmI() }
            launch { statsLoop() }
            if (Repo.data.value.settings.failover) launch { guardLoop() }
        }
    }

    private suspend fun whereAmI() {
        Engine.exit.value = Repo.Where()
        repeat(3) {
            val r = Core.fetch(FetchRequest(op = "whoami", via = "core", tag = tag, timeout = 8000))
            if (r.ok) { Engine.exit.value = Repo.Where(r.ip, r.loc); return }
            delay(4000)
        }
    }

    @Volatile private var downSeen = 0L
    private suspend fun statsLoop() {
        var pu = -1L; var pd = -1L; var baseU = Engine.traffic.value.upTotal; var baseD = Engine.traffic.value.downTotal; var at = System.nanoTime()
        if (Engine.state.value.phase == Phase.Connecting) { baseU = 0; baseD = 0 }
        var tick = 0
        while (true) {
            val st = Core.stats().filterKeys { it != Config.DIRECT && it != Config.BLOCK && it != Config.DNS }
            val u = st.values.sumOf { it.getOrElse(0) { 0 } }; val d = st.values.sumOf { it.getOrElse(1) { 0 } }
            val now = System.nanoTime(); val dt = (now - at) / 1e9; at = now
            if (pu >= 0) {
                val us = ((u - pu).coerceAtLeast(0) / dt).toLong(); val ds = ((d - pd).coerceAtLeast(0) / dt).toLong()
                val t = Engine.traffic.value
                Engine.traffic.value = Traffic(us, ds, baseU + u, baseD + d, t.upLine.drop(1) + us.toFloat(), t.downLine.drop(1) + ds.toFloat())
            }
            pu = u; pd = d; downSeen = d
            if (screenOn && tick++ % 2 == 0) notifyNow()
            delay(if (screenOn) 1000 else 5000)
        }
    }

    /** Сторож: если канал молчит и проверка дважды не прошла — чиним, а если не вышло, уходим на лучший живой сервер. */
    private suspend fun guardLoop() {
        var bad = 0; var last = -1L
        while (true) {
            delay(if (bad > 0) 1000 else if (screenOn) 10_000 else 120_000)
            if (Engine.state.value.phase != Phase.On || !online) { bad = 0; continue }
            if (last >= 0 && downSeen - last > 4096 && bad == 0) { last = downSeen; continue } // данные идут — не мешаем
            last = downSeen
            if (probe(4000)) { bad = 0; Engine.state.value.let { if (it.warn) set(Phase.On) }; continue }
            if (++bad < 2) continue
            val d = Repo.data.value; val cur = d.current ?: continue
            set(Phase.Reconnecting, "Связь пропала, восстанавливаю")
            if (launchCore(cur, d) == null && probe(3000)) { bad = 0; set(Phase.On); continue }
            val next = nextServer(cur, setOf(cur.id))
            if (next != null) { Repo.select(next.id); Repo.say("${short(cur)} пропал, переключился на ${short(next)}"); scope.launch { connect(keepTun = true) }; return }
            set(Phase.On, "Сервер не отвечает", warn = true)
            delay(15_000)
        }
    }

    /** Wi-Fi ↔ LTE: старые сокеты мертвы, поднимаем ядро заново на том же TUN — без разрыва VPN. */
    private var hopJob: Job? = null
    private fun hop() {
        hopJob?.cancel()
        val name = net?.let(::netName) ?: "сеть"
        hopJob = scope.launch {
            delay(600)
            if (Engine.state.value.phase == Phase.On) {
                set(Phase.Reconnecting, "Сеть сменилась на $name — ищу рабочий сервер")
                Repo.say("Сеть сменилась на $name — проверяю сервер")
                connect(keepTun = true)
            }
            Repo.refreshHome(true)
        }
    }
    private fun netName(n: Network): String {
        val c = cm.getNetworkCapabilities(n) ?: return "сеть"
        return when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "мобильный интернет"
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "проводная сеть"
            else -> "другая сеть"
        }
    }

    private fun fail(why: String) {
        teardown()
        Engine.state.value = VpnState(Phase.Failed, 0, Engine.state.value.server, why, true)
        Repo.say(why)
        finish()
    }

    private fun shutdown(stop: Boolean = true) {
        main?.cancel(); teardown()
        Engine.state.value = VpnState(); Engine.traffic.value = Traffic(); Engine.exit.value = Repo.Where()
        if (stop) finish()
    }

    private fun teardown() {
        loops?.cancel(); hopJob?.cancel()
        if (net != null) runCatching { cm.unregisterNetworkCallback(watcher) }
        net = null
        if (Core.ready) Core.stop()
        runCatching { tun?.close() }; tun = null
    }

    private fun finish() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); runCatching { TileService.requestListeningState(this, android.content.ComponentName(this, LazTile::class.java)) } }

    // ── уведомление ──────────────────────────────────────────────────────
    private fun foreground() {
        // из фона Android может отказать в foreground — VPN от этого падать не должен
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, note()) }
    }
    private fun notifyNow() { if (Engine.active) runCatching { nm.notify(1, note()) } }

    private fun note(): Notification {
        val st = Engine.state.value; val t = Engine.traffic.value; val sv = Repo.data.value.current
        val name = sv?.let { Countries.stripFlag(it.name) } ?: "Лаз"
        val text = when {
            st.note.isNotEmpty() -> st.note
            st.phase == Phase.On -> "↓ ${speed(t.down)}   ↑ ${speed(t.up)}   ·   ${bytes(t.downTotal + t.upTotal)}"
            st.phase == Phase.Paused -> "Пауза: VPN вернётся сам"
            else -> "Подключаюсь"
        }
        fun pi(a: String, r: Int) = PendingIntent.getService(this, r, Intent(this, LazVpnService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(name).setContentText(text)
            .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Отключить", pi(STOP, 1)).build())
            .addAction(Notification.Action.Builder(null, if (st.phase == Phase.Paused) "Вернуть сейчас" else "Пауза 5 минут", pi(if (st.phase == Phase.Paused) RESUME else PAUSE, if (st.phase == Phase.Paused) 3 else 2)).build())
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }.build()
    }

    companion object {
        const val START = "app.laz.START"; const val STOP = "app.laz.STOP"; const val SWAP = "app.laz.SWAP"; const val PAUSE = "app.laz.PAUSE"; const val RESUME = "app.laz.RESUME"
        private const val PAUSE_MS = 300_000L; private const val NO_NET = "Нет сети, жду"
        private const val CH = "vpn"
    }
}
