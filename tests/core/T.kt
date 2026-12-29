import app.laz.core.*
import app.laz.data.*
import kotlinx.coroutines.*
import java.io.File
fun main(a: Array<String>) = runBlocking {
    val dir = File("/var/tmp/w/test"); val assets = File("/home/user/laz/app/assets")
    Core.load(assets, "/var/tmp/tc/host/liblaz.so"); println("core ${Core.version}")
    val body = File(dir, "links.txt").readText()
    val r = Sub.parse(File(dir, "sub.b64").readText(), mapOf("Profile-Title" to "base64:0KHRg9C/0LXRgNGB0LXRgtGM"), "g")
    println("servers ${r.servers.size} skipped ${r.skipped} meta ${r.meta}")
    for (s in r.servers) println("  ${s.country.padEnd(2)} ${s.name} | ${s.proto} ${s.transport} ${s.security} ins=${s.insecure} | ${s.desc}")
    val st = Settings()
    suspend fun ping(list: List<Server>, s: Settings, tag: String) { val t = System.nanoTime(); println("== $tag")
        Core.ping(PingRequest(list.map { PingItem(it.id, Config.ping(it, s, null)) }, s.pingUrl, "https://www.gstatic.com/generate_204", s.pingTimeout, s.pingConc, geo = true)).collect { l -> for (e in l) if (e.t != "start") println("  %5d ms  %-22s %s rtt=%d full=%d %s %s %s".format((System.nanoTime() - t) / 1000000, list.first { it.id == e.id }.name.take(22), e.t, e.rtt, e.full, e.loc, e.ip, e.err.take(160))) }
        println("  total ${(System.nanoTime() - t) / 1000000} ms") }
    ping(r.servers, st, "все"); ping(r.servers, st.copy(fragment = 1, mux = true, hyUp = 50, hyDown = 100), "фрагментация+mux+brutal")
    // 100 серверов разом
    val many = (0 until 100).map { i -> r.servers[i % 6].copy(id = "m$i") }
    val t = System.nanoTime(); var ok = 0; Core.ping(PingRequest(many.map { PingItem(it.id, Config.ping(it, st, null)) }, st.pingUrl, "", 4000, 32)).collect { l -> ok += l.count { it.t == "ok" } }; println("100 серверов: $ok живых за ${(System.nanoTime() - t) / 1000000} мс")
    // боевые конфиги: все режимы
    val js = Sub.parse(File(dir, "xray.json").readText(), emptyMap(), "j").servers; println("json: ${js.map { it.name + "/" + it.kind2() + "/" + it.desc + "/" + it.country }}")
    val rt = HappRouting("x", "true", "DoH", "https://8.8.8.8/dns-query", "8.8.8.8", "DoU", "", "77.88.8.8", DirectSites = listOf("geosite:category-ru", "geosite:nope"), DirectIp = listOf("geoip:private"), BlockSites = listOf("geosite:category-ads-all"), DnsHosts = mapOf("a.b" to "1.2.3.4"))
    var n = 0; var bad = 0
    for (sv in r.servers.take(12) + js) for (m in 0..2) for (home in listOf("RU", "US", "")) for (g in listOf(null, rt, rt.copy(GlobalProxy = "false"))) {
        val d = AppData(groups = listOf(Group(sv.group, "g", routing = g, fragment = "10-30,5-10")), servers = listOf(sv), settings = Settings(routing = m, ads = true, lan = m != 1, directSites = listOf("https://foo.ru/x", "10.0.0.0/8", "*.bar.com"), blockSites = listOf("ads.x"), ipv6 = m == 1, blockQuic = m == 2), home = home)
        val c = Config.run(sv, d, geo = assets); n++; Core.validate(c)?.let { bad++; if (bad < 6) println("BAD ${sv.name} m=$m home=$home: $it") }
    }
    println("конфигов проверено: $n, плохих: $bad")
    for (x in listOf("happ://crypt3/abc", "hiddify://import/https://a.b/sub#Имя", "hiddify://install-sub?url=https%3A%2F%2Fa.b%2Fs%3Ft%3D1&name=N", "https://a.b/sub#X?fallback-url=https%3A%2F%2Fc.d%2Fe", "laz://import/" + body.lines()[0], "мусор", "тут ссылка https://z.z/q вот", "ssr://xx", body)) println(Sub.classify(x).let { when (it) { is Sub.Import.Url -> "URL ${it.url} | ${it.name} | ${it.fallback}"; is Sub.Import.Servers -> "SRV ${it.list.size} skip ${it.skipped}"; is Sub.Import.Bad -> "BAD ${it.why}"; else -> "$it" } })
    val f = Core.fetch(FetchRequest(url = "http://127.0.0.1:7100/sub", headers = mapOf("User-Agent" to "Laz/1.0")))
    val g = Sub.apply(Group("g", "tmp", "http://127.0.0.1:7100/sub"), Sub.parse(f.body, f.headers, "g"), "", 1); println("${g.copy(routing = null)}"); println(g.routing)
    println(Core.logs(0).takeLast(4).map { it.m.take(200) })
    println(Config.complement(listOf(0x0A000000L to 8, 0xAC100000L to 12, 0xC0A80000L to 16)).size)
    File(dir, "run.json").writeText(Config.run(r.servers[0], AppData(servers = r.servers, groups = listOf(Group("g", "g")), home = "RU"), geo = assets))
    System.exit(0)
}
fun Server.kind2() = "$proto $transport $security"
