package app.laz.data

import app.laz.core.J
import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.util.Base64

class Url(
    val scheme: String, val user: String, val host: String, val port: String, val path: String,
    val query: Map<String, String>, val fragment: String,
) {
    operator fun get(vararg keys: String): String { for (k in keys) query[k.lowercase()]?.let { if (it.isNotEmpty()) return it }; return "" }
}

/** %XX → UTF-8, «+» остаётся плюсом (в ключах Reality и base64 это важно). */
fun pct(s: String): String {
    if ('%' !in s) return s
    val out = java.io.ByteArrayOutputStream(s.length)
    var i = 0
    val b = s.toByteArray()
    while (i < b.size) {
        if (b[i] == '%'.code.toByte() && i + 2 < b.size) {
            val h = Character.digit(b[i + 1].toInt().toChar(), 16); val l = Character.digit(b[i + 2].toInt().toChar(), 16)
            if (h >= 0 && l >= 0) { out.write(h * 16 + l); i += 3; continue }
        }
        out.write(b[i].toInt()); i++
    }
    return out.toByteArray().toString(Charsets.UTF_8)
}

fun b64(s: String): String? {
    val t = s.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/').trimEnd('=')
    if (t.isEmpty() || t.any { !(it.isLetterOrDigit() && it.code < 128 || it == '+' || it == '/') }) return null
    return runCatching { Base64.getDecoder().decode(t + "=".repeat((4 - t.length % 4) % 4)).toString(Charsets.UTF_8) }.getOrNull()
}

fun splitUrl(link: String): Url? {
    val se = link.indexOf("://"); if (se <= 0) return null
    var rest = link.substring(se + 3)
    val frag = rest.substringAfter('#', ""); rest = rest.substringBefore('#')
    val q = rest.substringAfter('?', ""); rest = rest.substringBefore('?')
    val at = rest.lastIndexOf('@')
    val user = if (at >= 0) rest.substring(0, at) else ""
    var hp = if (at >= 0) rest.substring(at + 1) else rest
    val sl = hp.indexOf('/')
    val path = if (sl >= 0) hp.substring(sl) else ""
    if (sl >= 0) hp = hp.substring(0, sl)
    val host: String; val port: String
    if (hp.startsWith("[")) { host = hp.substring(1).substringBefore(']'); port = hp.substringAfter("]:", "") }
    else { host = hp.substringBefore(':'); port = hp.substringAfter(':', "") }
    val m = LinkedHashMap<String, String>()
    if (q.isNotEmpty()) for (p in q.split('&')) { val k = p.substringBefore('='); if (k.isNotEmpty()) m[k.lowercase()] = pct(p.substringAfter('=', "")) }
    return Url(link.substring(0, se).lowercase(), user, host, port, path, m, pct(frag))
}

fun sid(vararg p: String): String = MessageDigest.getInstance("SHA-1").digest(p.joinToString("\u0000").toByteArray()).take(9).joinToString("") { "%02x".format(it) }

private fun JsonObjectBuilder.s(k: String, v: String?) { if (!v.isNullOrEmpty()) put(k, v) }
private fun list(v: String) = JsonArray(v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { JsonPrimitive(it) })
private fun yes(v: String) = v == "1" || v.equals("true", true)

object Links {
    val SCHEMES = listOf("vless", "vmess", "trojan", "ss", "hysteria2", "hy2", "wireguard", "wg", "socks", "socks5")
    private val UNSUPPORTED = listOf("ssr", "tuic", "hysteria", "juicity", "naive+https", "anytls", "snell", "mieru")

    fun isLink(s: String) = SCHEMES.any { s.startsWith("$it://", true) }
    fun isUnsupported(s: String) = UNSUPPORTED.any { s.startsWith("$it://", true) }

    /** Любая поддерживаемая ссылка → Server. null, если не разобрали. */
    fun parse(raw: String, group: String): Server? = runCatching {
        val link = raw.trim()
        when (link.substringBefore("://").lowercase()) {
            "vless" -> vless(link, group)
            "vmess" -> vmess(link, group)
            "trojan" -> trojan(link, group)
            "ss" -> ss(link, group)
            "hysteria2", "hy2" -> hy2(link, group)
            "wireguard", "wg" -> wg(link, group)
            "socks", "socks5" -> socks(link, group)
            else -> null
        }
    }.getOrNull()

    private fun make(
        group: String, link: String, frag: String, proto: String, host: String, port: Int, outbound: JsonObject,
        transport: String = "", security: String = "", insecure: Boolean = false, desc: String = "",
    ): Server? {
        if (host.isBlank() || port !in 1..65535) return null
        val name = frag.substringBefore("?serverDescription=").trim().ifEmpty { "$host:$port" }
        val d = desc.ifEmpty { frag.substringAfter("?serverDescription=", "").let { b64(it) ?: "" } }.take(60)
        return Server(
            id = sid(group, link.substringBefore('#')), group = group, name = name, proto = proto, host = host, port = port,
            transport = transport, security = security, outbound = outbound.toString(), link = link, desc = d,
            country = Countries.detect(name, host), insecure = insecure,
        )
    }

    // ── общие streamSettings для vless/vmess/trojan ──
    private fun stream(u: Url, net0: String, sec0: String, host: String): JsonObject = buildJsonObject {
        val net = when (net0.lowercase()) { "", "tcp", "raw" -> "raw"; "splithttp", "xhttp" -> "xhttp"; "websocket", "ws" -> "ws"; "mkcp", "kcp" -> "kcp"; "gun", "grpc" -> "grpc"; else -> net0.lowercase() }
        val sec = sec0.lowercase().let { if (it == "none") "" else it }
        put("network", net)
        val h = u["host"]; val path = u["path"]
        when (net) {
            "raw" -> if (u["headertype"] == "http") putJsonObject("rawSettings") { putJsonObject("header") {
                put("type", "http")
                putJsonObject("request") {
                    put("path", list(path.ifEmpty { "/" }))
                    if (h.isNotEmpty()) putJsonObject("headers") { put("Host", list(h)) }
                }
            } }
            "ws" -> putJsonObject("wsSettings") { put("path", path.ifEmpty { "/" }); s("host", h) }
            "httpupgrade" -> putJsonObject("httpupgradeSettings") { put("path", path.ifEmpty { "/" }); s("host", h) }
            "grpc" -> putJsonObject("grpcSettings") { put("serviceName", u["servicename", "path"]); s("authority", u["authority"]); if (u["mode"] == "multi") put("multiMode", true) }
            "xhttp" -> putJsonObject("xhttpSettings") {
                put("path", path.ifEmpty { "/" }); s("host", h); s("mode", u["mode"])
                u["extra"].takeIf { it.isNotEmpty() }?.let { e -> runCatching { J.parseToJsonElement(e).jsonObject }.getOrNull()?.let { put("extra", it) } }
            }
            "kcp" -> putJsonObject("kcpSettings") {}
        }
        if (sec.isNotEmpty()) put("security", sec)
        val sni = u["sni", "peer", "servername"].ifEmpty { h.substringBefore(',').ifEmpty { if (host.any { it.isLetter() } && ':' !in host) host else "" } }
        val fp = u["fp"]
        when (sec) {
            "tls" -> putJsonObject("tlsSettings") {
                s("serverName", sni); put("fingerprint", fp.ifEmpty { "chrome" })
                u["alpn"].takeIf { it.isNotEmpty() }?.let { put("alpn", list(it)) }
                if (yes(u["allowinsecure", "insecure", "skip-cert-verify"])) put("allowInsecure", true)
                s("echConfigList", u["ech"]); s("pinnedPeerCertSha256", u["pcs"]); s("verifyPeerCertByName", u["vcn"])
            }
            "reality" -> putJsonObject("realitySettings") {
                s("serverName", sni); put("fingerprint", fp.ifEmpty { "chrome" }); put("publicKey", u["pbk"]); put("shortId", u["sid"]); s("spiderX", u["spx"]); s("mldsa65Verify", u["pqv"])
            }
        }
        val fm = u["fm"].takeIf { it.isNotEmpty() }?.let { runCatching { J.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (fm != null) put("finalmask", fm)
        else if (net == "kcp") putJsonObject("finalmask") { putJsonArray("udp") {
            val ht = u["headertype"]
            if (ht.isNotEmpty() && ht != "none") addJsonObject { put("type", "mkcp-legacy"); putJsonObject("settings") { put("header", ht.removeSuffix("-video").replace("wechat", "wechat")); if (ht == "dns") s("value", h) } }
            addJsonObject { put("type", "mkcp-legacy"); putJsonObject("settings") { s("value", u["seed"]) } }
        } }
    }

    private fun vless(link: String, g: String): Server? {
        val u = splitUrl(link) ?: return null
        val port = u.port.toIntOrNull() ?: 443
        val sec = u["security"].ifEmpty { if (u["pbk"].isNotEmpty()) "reality" else "none" }
        val enc = u["encryption"].ifEmpty { "none" }
        val o = buildJsonObject {
            put("protocol", "vless")
            putJsonObject("settings") { put("address", u.host); put("port", port); put("id", pct(u.user)); put("encryption", enc); s("flow", u["flow"].takeIf { it != "none" }) }
            put("streamSettings", stream(u, u["type"], sec, u.host))
        }
        return make(g, link, u.fragment, "vless", u.host, port, o, net(u["type"]), if (sec == "none" && enc != "none") "enc" else sec, yes(u["allowinsecure", "insecure"]) && sec == "tls")
    }

    private fun net(t: String) = when (t.lowercase()) { "", "raw", "tcp" -> "tcp"; "splithttp" -> "xhttp"; "websocket" -> "ws"; "mkcp" -> "kcp"; else -> t.lowercase() }

    private fun trojan(link: String, g: String): Server? {
        val u = splitUrl(link) ?: return null
        val port = u.port.toIntOrNull() ?: 443
        val sec = u["security"].ifEmpty { "tls" }
        val o = buildJsonObject {
            put("protocol", "trojan")
            putJsonObject("settings") { put("address", u.host); put("port", port); put("password", pct(u.user)) }
            put("streamSettings", stream(u, u["type"], sec, u.host))
        }
        return make(g, link, u.fragment, "trojan", u.host, port, o, net(u["type"]), sec, yes(u["allowinsecure", "insecure"]))
    }

    private fun vmess(link: String, g: String): Server? {
        val body = link.substringAfter("://")
        val js = b64(body.substringBefore('#'))?.let { runCatching { J.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (js == null) { // vmess://uuid@host:port?type=…
            val u = splitUrl(link) ?: return null
            if (u.user.isEmpty()) return null
            val port = u.port.toIntOrNull() ?: 443
            val sec = u["security"].ifEmpty { "none" }
            return make(g, link, u.fragment, "vmess", u.host, port, vmessOut(u.host, port, pct(u.user), u["encryption"].ifEmpty { "auto" }, stream(u, u["type"], sec, u.host)), net(u["type"]), sec, yes(u["allowinsecure"]))
        }
        fun f(k: String) = (js[k] as? JsonPrimitive)?.contentOrNull ?: ""
        val host = f("add"); val port = f("port").toIntOrNull() ?: return null
        val t = f("net"); val sec = f("tls").ifEmpty { "none" }
        val m = mapOf(
            "host" to f("host"), "path" to f("path"), "headertype" to f("type"), "sni" to f("sni"), "alpn" to f("alpn"), "fp" to f("fp"),
            "servicename" to f("path"), "mode" to f("type").takeIf { t == "grpc" || t == "xhttp" || t == "splithttp" }.orEmpty(), "seed" to f("path"),
            "allowinsecure" to f("allowInsecure").ifEmpty { f("insecure") }, "pbk" to f("pbk"), "sid" to f("sid"), "extra" to f("extra"),
        )
        val u = Url("vmess", "", host, "$port", "", m, f("ps"))
        return make(g, link, f("ps"), "vmess", host, port, vmessOut(host, port, f("id"), f("scy").ifEmpty { "auto" }, stream(u, t, sec, host)), net(t), sec, yes(m["allowinsecure"]!!), b64(f("serverDescription")) ?: f("serverDescription"))
    }

    private fun vmessOut(h: String, p: Int, id: String, scy: String, st: JsonObject) = buildJsonObject {
        put("protocol", "vmess")
        putJsonObject("settings") { put("address", h); put("port", p); put("id", id); put("security", scy) }
        put("streamSettings", st)
    }

    private fun ss(link: String, g: String): Server? {
        var u = splitUrl(link) ?: return null
        var cred = pct(u.user).let { if (':' in it) it else b64(it) ?: it }
        if (u.user.isEmpty()) { // ss://base64(method:pass@host:port)#name
            val d = b64(link.substringAfter("://").substringBefore('#').substringBefore('?')) ?: return null
            val at = d.lastIndexOf('@'); if (at < 0) return null
            cred = d.substring(0, at)
            val hp = d.substring(at + 1)
            u = Url("ss", "", hp.substringBeforeLast(':').trim('[', ']'), hp.substringAfterLast(':'), "", u.query, u.fragment)
        }
        val port = u.port.trimEnd('/').toIntOrNull() ?: return null
        if (u["plugin"].let { it.isNotEmpty() && it != "none" }) return null // SIP003-плагины Xray не умеет
        val o = buildJsonObject {
            put("protocol", "shadowsocks")
            putJsonObject("settings") { put("address", u.host); put("port", port); put("method", cred.substringBefore(':')); put("password", cred.substringAfter(':')) }
            if (u["type"].isNotEmpty() || u["security"].isNotEmpty()) put("streamSettings", stream(u, u["type"], u["security"], u.host))
        }
        return make(g, link, u.fragment, "shadowsocks", u.host, port, o, net(u["type"]), cred.substringBefore(':'))
    }

    private fun hy2(link: String, g: String): Server? {
        val u = splitUrl(link) ?: return null
        // порт может быть «443», «443,20000-50000» или «20000-50000»
        val ports = u.port.ifEmpty { "443" }.trimEnd('/')
        val hop = listOf(u["mport"], ports.takeIf { ',' in it || '-' in it }.orEmpty()).firstOrNull { it.isNotEmpty() }.orEmpty()
        val port = Regex("\\d+").find(ports)?.value?.toIntOrNull() ?: 443
        val insecure = yes(u["insecure", "allowinsecure"])
        val pin = u["pinsha256", "pcs"].replace(":", "")
        val sni = u["sni", "peer"].ifEmpty { if (u.host.any { it.isLetter() } && ':' !in u.host) u.host else "" }
        val o = buildJsonObject {
            put("protocol", "hysteria")
            putJsonObject("settings") { put("version", 2); put("address", u.host); put("port", port) }
            putJsonObject("streamSettings") {
                put("network", "hysteria"); put("security", "tls")
                putJsonObject("tlsSettings") {
                    s("serverName", sni); put("alpn", list(u["alpn"].ifEmpty { "h3" }))
                    if (pin.length == 64) put("pinnedPeerCertSha256", pin) else if (insecure) put("allowInsecure", true)
                    s("echConfigList", u["ech"])
                }
                putJsonObject("hysteriaSettings") { put("version", 2); put("auth", pct(u.user).ifEmpty { u["auth"] }) }
                val fm = u["fm"].takeIf { it.isNotEmpty() }?.let { runCatching { J.parseToJsonElement(it).jsonObject }.getOrNull() }
                put("finalmask", fm ?: buildJsonObject {
                    val udp = buildJsonArray {
                        if (hop.isNotEmpty()) addJsonObject { put("type", "udphop"); putJsonObject("settings") {
                            put("mode", "intervalLocal,intervalRemote"); put("remotePorts", hop.replace(':', '-'))
                            put("interval", u["hop-interval", "mportHopInt", "hopinterval"].removeSuffix("s").toIntOrNull()?.coerceAtLeast(5)?.toString() ?: "20-30")
                        } }
                        if (u["obfs"].isNotEmpty() && u["obfs"] != "none") addJsonObject { put("type", "salamander"); putJsonObject("settings") { put("password", u["obfs-password", "obfspassword", "obfsparam"]) } }
                    }
                    if (udp.isNotEmpty()) put("udp", udp)
                })
            }
        }
        return make(g, link, u.fragment, "hysteria2", u.host, port, o, if (hop.isNotEmpty()) "hop" else "quic", if (u["obfs"].isNotEmpty()) "obfs" else "tls", insecure && pin.length != 64)
    }

    private fun wg(link: String, g: String): Server? {
        val u = splitUrl(link) ?: return null
        val port = u.port.toIntOrNull() ?: 51820
        val o = buildJsonObject {
            put("protocol", "wireguard")
            putJsonObject("settings") {
                put("noKernelTun", true)
                put("secretKey", pct(u.user).ifEmpty { u["privatekey", "secretkey"] })
                put("address", list(u["address", "ip"].ifEmpty { "10.0.0.2/32" }))
                u["mtu"].toIntOrNull()?.let { put("mtu", it) }
                u["reserved"].takeIf { it.isNotEmpty() }?.let { r -> put("reserved", JsonArray(r.split(',').mapNotNull { it.trim().toIntOrNull() }.map { JsonPrimitive(it) })) }
                putJsonArray("peers") { addJsonObject {
                    put("publicKey", u["publickey", "peerpublickey"]); s("preSharedKey", u["presharedkey", "psk"])
                    put("endpoint", (if (':' in u.host) "[${u.host}]" else u.host) + ":$port")
                    put("keepAlive", u["keepalive", "persistentkeepalive"].toIntOrNull() ?: 25)
                } }
            }
        }
        return make(g, link, u.fragment, "wireguard", u.host, port, o, "udp", "wg")
    }

    private fun socks(link: String, g: String): Server? {
        val u = splitUrl(link) ?: return null
        val cred = pct(u.user).let { if (':' in it || it.isEmpty()) it else b64(it) ?: it }
        val port = u.port.trimEnd('/').toIntOrNull() ?: 1080
        val o = buildJsonObject {
            put("protocol", "socks")
            putJsonObject("settings") { put("address", u.host); put("port", port); s("user", cred.substringBefore(':')); s("pass", cred.substringAfter(':', "")) }
        }
        return make(g, link, u.fragment, "socks", u.host, port, o, "tcp", "none")
    }

    // ── JSON-конфиг Xray (подписки Happ/Remnawave) ──
    fun fromConfig(cfg: JsonObject, group: String, index: Int): Server? {
        val outs = cfg["outbounds"] as? JsonArray ?: return null
        val main = outs.map { it.jsonObject }.firstOrNull { it.str("protocol") !in listOf("freedom", "blackhole", "dns", "loopback", "") } ?: return null
        val st = main["settings"] as? JsonObject
        val ep = (st?.get("vnext") as? JsonArray ?: st?.get("servers") as? JsonArray)?.firstOrNull()?.jsonObject ?: st
        val name = cfg.str("remarks").ifEmpty { cfg.str("name") }.ifEmpty { "Конфиг ${index + 1}" }
        val host = ep?.str("address").orEmpty()
        val ss = main["streamSettings"] as? JsonObject
        val meta = cfg["meta"] as? JsonObject
        val banner = listOf(meta?.str("bannerUrl").orEmpty(), meta?.str("banner").orEmpty())
            .firstOrNull { it.startsWith("https://", true) || it.startsWith("http://", true) }.orEmpty().take(500)
        val multi = outs.count { it.jsonObject.str("protocol") == main.str("protocol") } > 1
        return Server(
            id = sid(group, "json", name, host, ep?.str("port").orEmpty(), index.toString()), group = group, name = name, proto = "json",
            host = host, port = ep?.str("port")?.toIntOrNull() ?: 0,
            transport = main.str("protocol").let { if (it == "hysteria") "hysteria2" else it } + if (multi) " ×" + outs.count { it.jsonObject.str("protocol") == main.str("protocol") } else "",
            security = ss?.str("security").orEmpty(), outbound = cfg.toString(),
            desc = meta?.str("serverDescription").orEmpty().take(240),
            country = Countries.detect(name, host),
            banner = banner,
            info = meta?.str("serverInfo").orEmpty().take(500),
        )
    }
}

fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
