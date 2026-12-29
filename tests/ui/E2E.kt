import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.os.Looper
import android.os.ParcelFileDescriptor
import app.laz.data.*
import app.laz.vpn.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as RC
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNetwork
import java.io.File

/** TUN подменяем именованным каналом, всё остальное настоящее: сервис, ядро, серверы на 127.0.0.1. */
@Implements(VpnService.Builder::class) class ShadowTun {
    @org.robolectric.annotation.RealObject lateinit var me: VpnService.Builder
    @Implementation fun addDisallowedApplication(p: String): VpnService.Builder { off += p; return me }
    @Implementation fun addAddress(a: String, l: Int): VpnService.Builder = me
    @Implementation fun addDnsServer(a: String): VpnService.Builder = me
    @Implementation fun addRoute(a: String, l: Int): VpnService.Builder = me
    @Implementation fun excludeRoute(p: android.net.IpPrefix): VpnService.Builder = me
    @Implementation fun setMetered(b: Boolean): VpnService.Builder = me
    @Implementation fun setConfigureIntent(i: android.app.PendingIntent?): VpnService.Builder = me
    @Implementation fun establish(): ParcelFileDescriptor { count++; last = off.toSet(); off.clear(); val f = File("/var/tmp/w/rob/tun$count"); f.delete(); ProcessBuilder("mkfifo", f.path).start().waitFor(); return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_WRITE) }
    companion object { var count = 0; val off = HashSet<String>(); var last: Set<String> = emptySet() }
}

@RunWith(RobolectricTestRunner::class)
@RC(sdk = [35], shadows = [ShadowTun::class])
class E2E {
    private val t0 = System.currentTimeMillis()
    private fun log(s: String) = println("%6.1f  %s".format((System.currentTimeMillis() - t0) / 1000.0, s))
    private fun wait(what: String, sec: Int = 40, f: () -> Boolean) { val e = System.currentTimeMillis() + sec * 1000; while (!f()) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); if (System.currentTimeMillis() > e) { log("✗ $what | ${Engine.state.value} | busy ${Repo.busy.value} | ${app.laz.core.Core.logs(0).takeLast(3)}"); if (Engine.state.value.phase == Phase.Failed) System.exit(3); return } }; log("✓ $what | ${Engine.state.value.phase} ${Repo.data.value.current?.name} ${Engine.state.value.note}") }

    private fun toasts() = Thread { kotlinx.coroutines.runBlocking { Repo.toast.collect { log("   «$it»") } } }.apply { isDaemon = true; start() }

    @Test fun all() {
        val app = RuntimeEnvironment.getApplication(); val pm = shadowOf(app.packageManager)
        for (p in listOf("com.vkontakte.android", "com.avito.android", "ru.ozon.app.android", "org.telegram.messenger")) pm.installPackage(android.content.pm.PackageInfo().apply { packageName = p; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = p; name = p } })
        Repo.init(app, "/var/tmp/tc/host/liblaz.so")
        toasts()
        // ── подписки ──
        Repo.import("http://127.0.0.1:7100/sub"); wait("подписка") { Repo.data.value.servers.size > 10 && Repo.busy.value.isEmpty() }
        log("   ${Repo.data.value.groups.last().run { "$title used=$used total=$total exp=$expire every=$updateHours support=$support info=$infoText apps=$apps routing=${routing?.Name} skipped=$skipped" }}")
        wait("пинг подписки") { Repo.pings.value.let { p -> Repo.data.value.servers.all { (p[it.id]?.state ?: 0) >= 2 } } }
        log("   живых ${Repo.pings.value.values.count { it.state == Ping.OK }} из ${Repo.data.value.servers.size}, страны ${Repo.pings.value.values.map { it.loc }.toSet()}")
        Repo.import("http://127.0.0.1:7100/picky"); wait("панель, которая пускает только Happ") { Repo.data.value.servers.count { it.group == Repo.data.value.groups.last().id } > 10 && Repo.busy.value.isEmpty() }
        Repo.import("http://127.0.0.1:7100/dead#Запасной?fallback-url=http%3A%2F%2F127.0.0.1%3A7100%2Fjson"); wait("мёртвая подписка с запасным адресом") { Repo.data.value.groups.last().updatedAt > 0 && Repo.busy.value.isEmpty() }
        log("   ${Repo.data.value.groups.last().run { "$title ${Repo.data.value.servers.last().name} err=$error" }}")
        val links = File("/var/tmp/w/test/links.txt").readLines(); Repo.import(links[7] + "\n" + links[0]); wait("локальные серверы") { Repo.data.value.servers.count { it.group == LOCAL } == 2 && Repo.pings.value.values.none { it.state == Ping.TEST } }
        val g = Repo.data.value.groups[1].id; fun srv(n: String, gr: String = g) = Repo.data.value.servers.first { it.group == gr && n in it.name }.id

        // ── VPN ──
        val sc = Robolectric.buildService(LazVpnService::class.java).create(); var id = 0; fun send(a: String) { sc.withIntent(Intent(a)).startCommand(0, ++id) }
        Repo.select(srv("Мёртвый")); send(LazVpnService.START); wait("старт с мёртвого → автозамена") { Engine.state.value.phase == Phase.On }
        log("   мимо VPN: ${ShadowTun.last}")
        wait("страна выхода") { Engine.exit.value.iso.isNotEmpty() }; log("   ${Engine.exit.value}")
        for (n in listOf("Hy2 obfs", "xhttp", "ss2022", "Нидерланды")) { Repo.select(srv(n)); val t = System.nanoTime(); send(LazVpnService.SWAP); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); wait("переключение на $n") { Engine.state.value.phase == Phase.On && Engine.state.value.server == srv(n) }; log("   за ${(System.nanoTime() - t) / 1000000} мс, TUN №${ShadowTun.count}") }
        val c0 = ShadowTun.count; Repo.settings { it.copy(ruKeep = setOf("com.avito.android")) }; wait("вернули Авито в VPN, TUN пересоздан") { ShadowTun.count > c0 && Engine.state.value.phase == Phase.On }; log("   мимо VPN: ${ShadowTun.last}")
        val cm = shadowOf(app.getSystemService(ConnectivityManager::class.java)); fun net(n: Network) = cm.networkCallbacks.toList().forEach { it.onAvailable(n) }
        net(ShadowNetwork.newInstance(1)); net(ShadowNetwork.newInstance(2)); Thread.sleep(700); wait("Wi-Fi → LTE") { Engine.state.value.phase == Phase.On }
        send(LazVpnService.PAUSE); wait("пауза") { Engine.state.value.phase == Phase.Paused }; send(LazVpnService.RESUME); wait("возврат") { Engine.state.value.phase == Phase.On }
        // ── сервер умирает на ходу ──
        File("/var/tmp/w/test/one.json").writeText("""{"inbounds":[{"port":7300,"listen":"127.0.0.1","protocol":"vless","settings":{"clients":[{"id":"6f1ab130-a2f1-4ea8-a6ee-a1b03828938a"}],"decryption":"none"}}],"outbounds":[{"protocol":"freedom"}]}""")
        val pr = ProcessBuilder("/var/tmp/tc/xray-linux", "run", "-c", "/var/tmp/w/test/one.json").redirectErrorStream(true).redirectOutput(File("/dev/null")).start(); Thread.sleep(1200)
        Repo.import("vless://6f1ab130-a2f1-4ea8-a6ee-a1b03828938a@127.0.0.1:7300?security=none&type=tcp#Смертник"); wait("добавлен") { Repo.data.value.servers.any { it.name == "Смертник" } }
        Repo.select(srv("Смертник", LOCAL)); send(LazVpnService.SWAP); Thread.sleep(300); wait("на смертнике") { Engine.state.value.phase == Phase.On }
        pr.destroyForcibly(); val t = System.nanoTime(); log("   убил сервер"); wait("сторож увёл на живой", 90) { Repo.data.value.current?.name != "Смертник" && Engine.state.value.phase == Phase.On }; log("   за ${(System.nanoTime() - t) / 1000000000} с")
        send(LazVpnService.STOP); wait("стоп") { Engine.state.value.phase == Phase.Off }
        log("файл данных ${File(app.filesDir, "laz.json").length()} байт")
    }
}
