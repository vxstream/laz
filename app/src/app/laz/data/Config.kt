package app.laz.data

import app.laz.core.Core
import app.laz.core.J
import kotlinx.serialization.json.*
import java.io.File

/** Собирает конфиги Xray: боевой (TUN) и микро-конфиг для прокси-пинга. */
object Config {
    const val PROXY = "proxy"; const val DIRECT = "direct"; const val BLOCK = "block"; const val DNS = "dns-out"
    private val SERVICE = setOf("freedom", "blackhole", "dns", "loopback")

    class Region(val iso: String, val domains: List<String>, val ips: List<String>)
    val REGIONS = listOf(
        Region("RU", listOf("geosite:category-ru", "geosite:tld-ru", "geosite:ru-available-only-inside", "geosite:vk", "geosite:avito", "geosite:ozon", "geosite:yandex", "domain:vk.com", "domain:userapi.com", "domain:max.ru", "domain:wildberries.ru", "domain:wbstatic.net", "domain:wb.ru"), listOf("geoip:ru")),
        Region("BY", listOf("domain:by", "domain:xn--90ais"), listOf("geoip:by")),
        Region("KZ", listOf("domain:kz", "domain:xn--80ao21a", "domain:kaspi.kz"), listOf("geoip:kz")),
        Region("UA", listOf("domain:ua"), listOf("geoip:ua")), Region("UZ", listOf("domain:uz"), listOf("geoip:uz")),
        Region("AM", listOf("domain:am"), listOf("geoip:am")), Region("GE", listOf("domain:ge"), listOf("geoip:ge")), Region("KG", listOf("domain:kg"), listOf("geoip:kg")),
        Region("CN", listOf("geosite:cn"), listOf("geoip:cn")), Region("IR", listOf("geosite:category-ir", "domain:ir"), listOf("geoip:ir")), Region("TR", listOf("domain:tr"), listOf("geoip:tr")),
    )
    fun region(s: Settings, home: String): Region? = REGIONS.firstOrNull { it.iso == if (s.region == "auto") home else s.region }

    private fun arr(l: Collection<String>) = JsonArray(l.map { JsonPrimitive(it) })
    private fun JsonObject.with(vararg p: Pair<String, JsonElement?>): JsonObject = JsonObject(LinkedHashMap(this).apply { for ((k, v) in p) if (v == null) remove(k) else put(k, v) })
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonObject.list(k: String) = this[k] as? JsonArray ?: JsonArray(emptyList())

    /** Настройки пользователя поверх outbound сервера: фрагментация, mux, скорость Hysteria, строгий TLS. */
    fun tune(src: JsonObject, s: Settings, g: Group?): JsonObject {
        var o = src
        val proto = o.str("protocol")
        var st = o.obj("streamSettings")
        // старый вид hysteriaSettings {up, down, congestion, udphop} → finalmask, иначе ядро их молча проигнорирует
        st["hysteriaSettings"]?.let { it as? JsonObject }?.let { hs ->
            if (listOf("up", "down", "congestion", "udphop").any { it in hs }) {
                val fm = st.obj("finalmask"); val q = fm.obj("quicParams")
                val hop = hs.obj("udphop").str("port")
                st = st.with(
                    "hysteriaSettings" to hs.with("up" to null, "down" to null, "congestion" to null, "udphop" to null),
                    "finalmask" to fm.with(
                        "quicParams" to q.with(*listOfNotNull(hs["congestion"]?.let { "congestion" to it }, hs["up"]?.let { "brutalUp" to it }, hs["down"]?.let { "brutalDown" to it }).toTypedArray()),
                        "udp" to JsonArray((if (hop.isNotEmpty()) listOf(buildJsonObject { put("type", "udphop"); putJsonObject("settings") { put("mode", "intervalLocal,intervalRemote"); put("remotePorts", hop); put("interval", hs.obj("udphop").str("interval").ifEmpty { "20-30" }) } }) else emptyList()) + fm.list("udp")),
                    ),
                )
            }
        }
        if (s.strictTls) (st["tlsSettings"] as? JsonObject)?.let { if ("allowInsecure" in it) st = st.with("tlsSettings" to it.with("allowInsecure" to null)) }
        if (proto == "hysteria" && (s.hyUp > 0 || s.hyDown > 0)) {
            val fm = st.obj("finalmask")
            st = st.with("finalmask" to fm.with("quicParams" to fm.obj("quicParams").with(
                "brutalUp" to JsonPrimitive("${s.hyUp.coerceAtLeast(5)}mbps"), "brutalDown" to JsonPrimitive("${s.hyDown.coerceAtLeast(5)}mbps"))))
        }
        val frag = when (s.fragment) { 1 -> s.fragLen + "," + s.fragDelay; 0 -> g?.fragment.orEmpty().takeIf { s.provider }.orEmpty(); else -> "" }
        val sec = st.str("security")
        if (frag.isNotEmpty() && proto != "hysteria" && (sec == "tls" || sec == "reality") && st.str("network") != "kcp") {
            val fm = st.obj("finalmask")
            if (fm.list("tcp").isEmpty()) st = st.with("finalmask" to fm.with("tcp" to buildJsonArray { addJsonObject { put("type", "fragment"); putJsonObject("settings") {
                put("packets", "tlshello"); put("length", frag.substringBefore(',')); put("delay", frag.substringAfter(',', "10-20"))
            } } }))
        }
        if (st.isNotEmpty()) o = o.with("streamSettings" to st)
        if (s.mux && proto in listOf("vless", "vmess", "trojan", "shadowsocks") && o.obj("settings").str("flow").isEmpty() && st.str("network").let { it != "xhttp" && it != "grpc" } && "mux" !in o)
            o = o.with("mux" to buildJsonObject { put("enabled", true); put("concurrency", 8); put("xudpConcurrency", 16); put("xudpProxyUDP443", "reject") })
        return o
    }

    private fun mainOut(outs: List<JsonObject>) = outs.firstOrNull { it.str("protocol") !in SERVICE } ?: outs.first()

    fun proxyTag(srv: Server): String = if (srv.proto != "json") PROXY else runCatching {
        val outs = J.parseToJsonElement(srv.outbound).jsonObject.list("outbounds").map { it.jsonObject }
        if (outs.count { it.str("protocol").isNotEmpty() && it.str("protocol") !in SERVICE } > 1) ""
        else mainOut(outs).str("tag").ifEmpty { PROXY }
    }.getOrDefault("")

    /** Микро-конфиг: только аутбаунд, без TUN, DNS и правил — поднимается за единицы миллисекунд. */
    fun ping(srv: Server, s: Settings, g: Group?): JsonObject {
        val src = J.parseToJsonElement(srv.outbound).jsonObject
        val outs = if (srv.proto == "json") {
            val all = src.list("outbounds").map { it.jsonObject }
            val m = mainOut(all)
            (listOf(m) + all.filter { it !== m }).map { tune(it, s, g) }
        } else listOf(tune(src, s, g).with("tag" to JsonPrimitive(PROXY)))
        return buildJsonObject { put("outbounds", JsonArray(outs)) }
    }

    /** Отдельная ping-проба на каждый proxy-outbound JSON-профиля. */
    fun pingCandidates(srv: Server, s: Settings, g: Group?): List<JsonObject> {
        if (srv.proto != "json") return listOf(ping(srv, s, g))
        val outs = J.parseToJsonElement(srv.outbound).jsonObject.list("outbounds").map { it.jsonObject }
            .filter { it.str("protocol").isNotEmpty() && it.str("protocol") !in SERVICE }
        if (outs.size < 2) return listOf(ping(srv, s, g))
        return outs.map { outbound -> buildJsonObject { put("outbounds", JsonArray(listOf(tune(outbound, s, g)))) } }
    }

    fun tun(mtu: Int, remote: Boolean) = buildJsonObject {
        put("tag", "tun"); put("protocol", "tun")
        putJsonObject("settings") { put("name", "laz0"); put("mtu", mtu) }
        putJsonObject("sniffing") { put("enabled", true); putJsonArray("destOverride") { add("http"); add("tls"); add("quic") }; put("routeOnly", !remote) }
    }

    private val CIDR = Regex("^[0-9a-fA-F:.]+(/\\d{1,3})?$")
    private fun isIp(e: String) = e.startsWith("geoip:") || (CIDR.matches(e) && (e.contains(':') || e.count { it == '.' } == 3))
    private fun norm(e: String) = e.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("*.").substringBefore('/').let { d ->
        val t = e.trim(); when { isIp(t) -> t; ':' in t && !t.startsWith("http") -> t; else -> "domain:$d" }
    }

    fun run(srv: Server, d: AppData, inbound: JsonObject = tun(d.settings.mtu, d.settings.sniffRemote), geo: File = Core.assets): String {
        val s = d.settings; val g = d.group(srv.group)
        val sites = geoCodes(File(geo, "geosite.dat")); val ips = geoCodes(File(geo, "geoip.dat"))
        fun clean(l: Collection<String>) = l.filter { e ->
            when {
                e.startsWith("geosite:") -> e.substring(8).substringBefore('@').trimStart('!').lowercase().let { sites.isEmpty() || it in sites }
                e.startsWith("geoip:") -> e.substring(6).trimStart('!').lowercase().let { ips.isEmpty() || it in ips }
                e.startsWith("ext:") -> false
                else -> true
            }
        }
        val policy = buildJsonObject {
            putJsonObject("levels") { putJsonObject("0") { put("handshake", 6); put("connIdle", 300); put("uplinkOnly", 2); put("downlinkOnly", 2) } }
            putJsonObject("system") { put("statsOutboundUplink", true); put("statsOutboundDownlink", true) }
        }
        val env = buildJsonObject { put("xray.location.asset", geo.absolutePath) }
        val dnsOut = buildJsonObject { put("tag", DNS); put("protocol", "dns"); putJsonObject("settings") { putJsonArray("rules") {
            addJsonObject { put("action", "hijack"); put("qType", "1,28") }
            addJsonObject { put("action", "return"); put("rCode", 0) } // HTTPS/SVCB и прочее — пустой ответ сразу, без ожидания
        } } }
        val hijack = buildJsonObject { put("inboundTag", arr(listOf("tun"))); put("network", "tcp,udp"); put("port", "53"); put("outboundTag", DNS) }
        val reg = region(s, d.home)
        val r = g?.routing?.takeIf { s.provider }

        // ── полный конфиг провайдера: его правила и DNS не трогаем, меняем только вход ──
        if (srv.proto == "json") {
            val src = J.parseToJsonElement(srv.outbound).jsonObject
            val outs = src.list("outbounds").map { tune(it.jsonObject, s, g) }.toMutableList()
            val tag = mainOut(outs).str("tag")
            if (tag.isEmpty()) { val m = outs.indexOf(mainOut(outs)); outs[m] = outs[m].with("tag" to JsonPrimitive(PROXY)) }
            val proxyOuts = outs.filter { it.str("protocol").isNotEmpty() && it.str("protocol") !in SERVICE }
            val sourceTags = proxyOuts.map { it.str("tag") }.filter { it.isNotEmpty() }.toSet()
            val routingSrc = src.obj("routing")
            val usedTags = (outs.map { it.str("tag") } + routingSrc.list("balancers").map { it.jsonObject.str("tag") })
                .filter { it.isNotEmpty() }.toMutableSet()
            fun freshTag(base: String): String {
                var candidate = base
                var suffix = 2
                while (candidate in usedTags) candidate = "$base-${suffix++}"
                usedTags += candidate
                return candidate
            }
            val failoverOuts = if (proxyOuts.size > 1) proxyOuts.mapIndexed { index, outbound ->
                freshTag("laz-failover-$index") to outbound
            } else emptyList()
            val failoverTag = if (failoverOuts.isNotEmpty()) freshTag("laz-failover") else ""
            val failoverRules = if (failoverOuts.isNotEmpty()) listOf(
                buildJsonObject {
                    put("tag", failoverTag)
                    put("selector", arr(failoverOuts.map { it.first }))
                    putJsonObject("strategy") { put("type", "leastPing") }
                    put("fallbackTag", failoverOuts.first().first)
                },
            ) else emptyList()
            outs += failoverOuts.map { (tag, outbound) -> outbound.with("tag" to JsonPrimitive(tag)) }
            if (outs.none { it.str("tag") == DNS }) outs += dnsOut
            if (outs.none { it.str("tag") == DIRECT }) outs += buildJsonObject { put("tag", DIRECT); put("protocol", "freedom") }
            val rules = routingSrc.list("rules").map { it.jsonObject }.mapNotNull { rule ->
                var x = rule
                val target = x.str("outboundTag")
                if (failoverTag.isNotEmpty() && target in sourceTags)
                    x = x.with("outboundTag" to null, "balancerTag" to JsonPrimitive(failoverTag))
                (x["inboundTag"] as? JsonArray)?.let { t -> x = x.with("inboundTag" to arr(t.map { it.jsonPrimitive.content }.flatMap { if (it in listOf("socks", "http", "mixed", "socks-in", "http-in", "tun-in")) listOf(it, "tun") else listOf(it) })) }
                for (k in listOf("domain", "ip", "source")) (x[k] as? JsonArray)?.let { a ->
                    val was = a.map { it.jsonPrimitive.content }; val now = clean(was)
                    if (now.isEmpty() && was.isNotEmpty()) return@mapNotNull null
                    if (now.size != was.size) x = x.with(k to arr(now))
                }
                x
            }
            val own = buildList {
                if (rules.none { it.str("outboundTag").let { t -> outs.firstOrNull { o -> o.str("tag") == t }?.str("protocol") == "dns" } }) add(hijack)
                if (rules.count { "domain" in it || "ip" in it } == 0 && s.routing == 1 && reg != null) {
                    add(buildJsonObject { put("domain", arr(clean(reg.domains))); put("outboundTag", DIRECT) })
                    add(buildJsonObject { put("ip", arr(clean(reg.ips + "geoip:private"))); put("outboundTag", DIRECT) })
                }
            }
            val observatory = if (failoverOuts.isNotEmpty()) src.obj("observatory").with(
                "subjectSelector" to arr((src.obj("observatory").list("subjectSelector").mapNotNull { (it as? JsonPrimitive)?.contentOrNull } + failoverOuts.map { it.first }).distinct()),
                "probeURL" to (src.obj("observatory")["probeURL"] ?: JsonPrimitive(g?.pingUrl?.takeIf { it.startsWith("http") } ?: "https://www.gstatic.com/generate_204")),
                "probeInterval" to (src.obj("observatory")["probeInterval"] ?: JsonPrimitive("3s")),
                "enableConcurrency" to JsonPrimitive(true),
            ) else src["observatory"]
            val dns = (src["dns"] as? JsonObject)?.let { dn -> dn.with("servers" to JsonArray(dn.list("servers").map { e ->
                (e as? JsonObject)?.let { o -> var y = o; for (k in listOf("domains", "expectIPs", "expectedIPs")) (o[k] as? JsonArray)?.let { a -> y = y.with(k to arr(clean(a.map { it.jsonPrimitive.content }))) }; y } ?: e
            })) } ?: buildJsonObject { putJsonArray("servers") { add(s.dnsRemote) }; put("queryStrategy", if (s.ipv6) "UseIP" else "UseIPv4") }
            return src.with(
                "log" to null, "api" to null, "metrics" to null, "remarks" to null, "meta" to null, "env" to env,
                "inbounds" to JsonArray(listOf(inbound)), "outbounds" to JsonArray(outs), "dns" to dns, "stats" to JsonObject(emptyMap()), "policy" to policy,
                "observatory" to observatory,
                "routing" to routingSrc.with("rules" to JsonArray(own + rules + if (failoverTag.isNotEmpty()) listOf(buildJsonObject { put("network", "tcp,udp"); put("balancerTag", failoverTag) }) else emptyList()),
                    "balancers" to JsonArray(routingSrc.list("balancers") + failoverRules)),
            ).toString()
        }

        // ── обычный сервер ──
        val direct = clean(s.directSites.map(::norm)); val viaProxy = clean(s.proxySites.map(::norm)); val block = clean(s.blockSites.map(::norm) + if (s.ads) listOf("geosite:category-ads-all") else emptyList())
        val regDomains = if (s.routing == 1 && reg != null) clean(reg.domains) else emptyList()
        val regIps = if (s.routing == 1 && reg != null) clean(reg.ips) else emptyList()
        val finalDirect = s.routing == 2 || r?.GlobalProxy == "false"
        val blocked = if (s.routing == 2) clean(listOf("geosite:ru-blocked", "geosite:youtube", "geosite:discord", "geosite:openai", "geosite:instagram", "geosite:facebook", "geosite:whatsapp", "geosite:twitter", "geosite:telegram", "geosite:signal")) else emptyList()
        val blockedIp = if (s.routing == 2) clean(listOf("geoip:ru-blocked", "geoip:telegram", "geoip:facebook", "geoip:twitter")) else emptyList()

        val rules = buildJsonArray {
            fun rule(to: String, domain: List<String> = emptyList(), ip: List<String> = emptyList()) {
                val (ii, dd) = domain.partition(::isIp)
                if (dd.isNotEmpty()) addJsonObject { put("domain", arr(dd)); put("outboundTag", to) }
                (ip + ii).takeIf { it.isNotEmpty() }?.let { l -> addJsonObject { put("ip", arr(l)); put("outboundTag", to) } }
            }
            addJsonObject { put("inboundTag", arr(listOf("dns-direct"))); put("outboundTag", DIRECT) }
            addJsonObject { put("inboundTag", arr(listOf("dns-remote"))); put("outboundTag", PROXY) }
            add(hijack)
            rule(BLOCK, block); rule(PROXY, viaProxy); rule(DIRECT, direct)
            if (r != null) { rule(BLOCK, clean(r.BlockSites), clean(r.BlockIp)); rule(PROXY, clean(r.ProxySites), clean(r.ProxyIp)); rule(DIRECT, clean(r.DirectSites), clean(r.DirectIp)) }
            if (s.lan) rule(DIRECT, listOf("geosite:private"), listOf("geoip:private"))
            rule(PROXY, blocked, blockedIp)
            rule(DIRECT, regDomains, regIps)
            if (s.blockQuic && !finalDirect && srv.proto != "hysteria2" && srv.proto != "wireguard") addJsonObject { put("network", "udp"); put("port", "443"); put("outboundTag", BLOCK) }
            addJsonObject { put("network", "tcp,udp"); put("outboundTag", if (finalDirect) DIRECT else PROXY) }
        }
        val directDns = (direct + r?.DirectSites.orEmpty().let(::clean) + regDomains).filterNot(::isIp).distinct()
        fun happDns(type: String, dom: String, ip: String) = when { type.isEmpty() -> ""; type.equals("DoH", true) && dom.isNotEmpty() -> dom; else -> ip }
        val remote = r?.let { happDns(it.RemoteDNSType, it.RemoteDNSDomain, it.RemoteDNSIP) }.orEmpty().ifEmpty { s.dnsRemote }
        val near = r?.let { happDns(it.DomesticDNSType, it.DomesticDNSDomain, it.DomesticDNSIP) }.orEmpty().ifEmpty { s.dnsDirect }
        return buildJsonObject {
            put("env", env)
            putJsonObject("dns") {
                put("queryStrategy", if (s.ipv6) "UseIP" else "UseIPv4"); put("serveStale", true)
                r?.DnsHosts?.takeIf { it.isNotEmpty() }?.let { h -> putJsonObject("hosts") { h.forEach { (k, v) -> put(k, v) } } }
                putJsonArray("servers") {
                    if (finalDirect) {
                        if (blocked.isNotEmpty()) addJsonObject { put("address", remote); put("tag", "dns-remote"); put("domains", arr(blocked)); put("skipFallback", true) }
                        addJsonObject { put("address", near); put("tag", "dns-direct") }
                    } else {
                        if (directDns.isNotEmpty()) addJsonObject { put("address", near); put("tag", "dns-direct"); put("domains", arr(directDns)); put("skipFallback", true) }
                        addJsonObject { put("address", remote); put("tag", "dns-remote") }
                        if (remote != "1.1.1.1") addJsonObject { put("address", "tcp://8.8.8.8"); put("tag", "dns-remote") }
                    }
                }
            }
            putJsonArray("inbounds") { add(inbound) }
            putJsonArray("outbounds") {
                add(tune(J.parseToJsonElement(srv.outbound).jsonObject, s, g).with("tag" to JsonPrimitive(PROXY)))
                addJsonObject { put("tag", DIRECT); put("protocol", "freedom"); putJsonObject("settings") { } }
                addJsonObject { put("tag", BLOCK); put("protocol", "blackhole") }
                add(dnsOut)
            }
            putJsonObject("routing") { put("domainStrategy", "AsIs"); put("rules", rules) }
            putJsonObject("stats") {}
            put("policy", policy)
        }.toString()
    }

    private fun geoCodes(f: File) = if (f.exists() && Core.ready) Core.geoCodes(f) else emptySet()

    /** Маршруты TUN «весь интернет минус локальная сеть» для Android < 13. */
    fun complement(exclude: List<Pair<Long, Int>>): List<Pair<Long, Int>> {
        val out = ArrayList<Pair<Long, Int>>()
        fun walk(base: Long, len: Int) {
            val size = 1L shl (32 - len)
            val hit = exclude.filter { (b, l) -> val e = b + (1L shl (32 - l)); base < e && b < base + size }
            when {
                hit.isEmpty() -> out += base to len
                hit.any { (b, l) -> l <= len && base >= b } -> {}
                else -> { walk(base, len + 1); walk(base + size / 2, len + 1) }
            }
        }
        walk(0, 0); return out
    }
}
