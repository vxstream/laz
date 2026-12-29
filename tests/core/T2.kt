import app.laz.core.*
import app.laz.data.*
import kotlinx.coroutines.*
import java.io.File
fun main() = runBlocking {
    val dir = File("/var/tmp/w/test"); val assets = File("/home/user/laz/app/assets"); Core.load(assets, "/var/tmp/tc/host/liblaz.so")
    val sv = Sub.parse(File(dir, "links.txt").readText(), emptyMap(), "g").servers; val js = Sub.parse(File(dir, "xray.json").readText(), emptyMap(), "g").servers[0]
    fun w(n: String, s: Server, st: Settings, r: HappRouting? = null) = File(dir, "$n.json").writeText(Config.run(s, AppData(servers = sv + js, groups = listOf(Group("g", "g", routing = r)), home = "RU", settings = st), geo = assets))
    w("a-hy2-obfs", sv[7], Settings()); w("b-json", js, Settings()); w("c-only-blocked", sv[1], Settings(routing = 2)); w("d-all-ads", sv[3], Settings(routing = 0, ads = true, sniffRemote = true))
    w("e-happ-global-off", sv[4], Settings(), HappRouting("x", "false", "DoH", "https://8.8.8.8/dns-query", "8.8.8.8", "DoU", "", "77.88.8.8", ProxySites = listOf("domain:google.com"), BlockSites = listOf("geosite:category-ads-all")))
    w("f-frag-mux", sv[2], Settings(fragment = 1, mux = true)); w("g-kcp", sv[9], Settings()); w("h-ss", sv[5], Settings()); w("i-reality-block", sv[0], Settings(blockSites = listOf("google.com"), directSites = listOf("speed.cloudflare.com")))
    val f = Core.fetch(FetchRequest(url = "http://127.0.0.1:7100/sub", headers = mapOf("User-Agent" to "Laz/1.0"))); val r = Sub.parse(f.body, f.headers, "g"); val g = Sub.apply(Group("g", "tmp", "http://127.0.0.1:7100/sub"), r, "", 1)
    println("${f.err} ${g.copy(routing = null)}\n${g.routing}"); System.exit(0)
}
