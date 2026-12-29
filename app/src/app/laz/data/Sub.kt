package app.laz.data

import app.laz.core.J
import kotlinx.serialization.json.*

/** Что удалось вытащить из ответа подписки: сервера + метаданные из хедеров или #строк тела. */
class SubResult(val servers: List<Server>, val skipped: Int, val meta: Map<String, String>, val routing: HappRouting?, val routingOff: Boolean)

object Sub {
    /** Все ключи, которые понимаем: Hiddify, Happ, Clash/v2board. HTTP-хедер важнее строки в теле. */
    private val KEYS = setOf(
        "profile-title", "profile-update-interval", "subscription-userinfo", "support-url", "profile-web-page-url",
        "profile-logo", "profile-color", "profile-brand", "profile-featured", "profile-vip",
        "announce", "announce-url", "content-disposition", "moved-permanently-to", "new-url", "new-domain", "fallback-url",
        "routing", "routing-enable", "test-url", "check-url-via-proxy", "change-user-agent",
        "sub-info-text", "sub-info-color", "sub-info-button-text", "sub-info-button-link", "sub-expire", "sub-expire-button-link",
        "per-app-proxy-mode", "per-app-proxy-list", "per-app-proxy-list-set",
        "fragment", "fragmentation-enable", "fragmentation-packets", "fragmentation-length", "fragmentation-interval",
    )

    fun parse(body: String, headers: Map<String, String>, group: String): SubResult {
        val meta = HashMap<String, String>()
        val servers = ArrayList<Server>(); var skipped = 0
        var routing: HappRouting? = null; var routingOff = false
        fun rule(l: String) {
            when {
                l.contains("routing/off") -> routingOff = true
                else -> b64(l.substringAfterLast('/').substringBefore('?'))?.let { runCatching { routing = decodeRouting(it) } }
            }
        }

        var text = body.trim().removePrefix("\uFEFF")
        if (!text.startsWith("{") && !text.startsWith("[") && !text.contains("://")) b64(text)?.let { if (it.contains("://") || it.trimStart().startsWith("[") || it.trimStart().startsWith("{")) text = it.trim() }

        // метаданные в комментариях (# или //) первых строк
        for (l in text.lineSequence().take(60)) {
            val t = l.trim()
            if (!t.startsWith("#") && !t.startsWith("//")) continue
            val kv = t.trimStart('#', '/', ' ')
            val k = kv.substringBefore(':').trim().lowercase()
            if (k in KEYS) meta[k] = kv.substringAfter(':').trim()
        }
        for ((k, v) in headers) if (k.lowercase() in KEYS && v.isNotBlank()) meta[k.lowercase()] = v.trim()

        val json = text.lineSequence().dropWhile { it.trim().startsWith("//") || it.trim().startsWith("#") }.joinToString("\n").trim()
        if (json.startsWith("{") || json.startsWith("[")) {
            runCatching {
                val e = J.parseToJsonElement(json)
                val list = if (e is JsonArray) e.map { it.jsonObject } else listOf(e.jsonObject)
                list.forEachIndexed { i, o ->
                    val s = if ("outbounds" in o) Links.fromConfig(o, group, i) else null
                    if (s != null) servers += s else skipped++
                }
            }
        } else for (line in text.lineSequence()) {
            val l = line.trim()
            when {
                l.isEmpty() || l.startsWith("#") || l.startsWith("//") -> {}
                l.startsWith("happ://routing/", true) -> rule(l)
                Links.isLink(l) -> Links.parse(l, group)?.let { servers += it } ?: run { skipped++ }
                Links.isUnsupported(l) -> skipped++
            }
        }
        meta["routing"]?.let { rule(it) }
        if (meta["routing-enable"].let { it == "0" || it == "false" }) routingOff = true
        // одинаковые ссылки в подписке встречаются — id должны остаться уникальными
        val seen = HashMap<String, Int>()
        val uniq = servers.map { s -> val n = seen.merge(s.id, 1, Int::plus)!!; if (n == 1) s else s.copy(id = s.id + "-" + n) }
        return SubResult(uniq, skipped, meta, routing, routingOff)
    }

    private fun decodeRouting(s: String): HappRouting {
        // булевы в профилях Happ приходят и строками, и true/false
        val o = J.parseToJsonElement(s).jsonObject.mapValues { (_, v) -> if (v is JsonPrimitive && !v.isString) JsonPrimitive(v.content) else v }
        return J.decodeFromJsonElement(HappRouting.serializer(), JsonObject(o))
    }

    fun text(v: String?): String {
        if (v == null) return ""
        if (v.startsWith("base64:", true)) return b64(v.substring(7)) ?: v.substring(7)
        return v
    }

    fun apply(g: Group, r: SubResult, finalUrl: String, now: Long): Group {
        val m = r.meta
        val info = m["subscription-userinfo"].orEmpty().split(';').mapNotNull { p ->
            val k = p.substringBefore('=').trim().lowercase(); val v = p.substringAfter('=', "").trim()
            if (k.isEmpty()) null else k to (v.toLongOrNull() ?: v.toDoubleOrNull()?.toLong() ?: 0L)
        }.toMap()
        val file = m["content-disposition"].orEmpty().let { cd ->
            Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(cd)?.groupValues?.get(1)?.let(::pct)
                ?: Regex("filename=\"?([^\";]+)").find(cd)?.groupValues?.get(1)
        }?.let(::cleanName)
        val title = text(m["profile-title"]).trim()
        var url = g.url
        val moved = m["new-url"] ?: m["moved-permanently-to"]
        if (moved != null && moved.startsWith("http")) url = moved
        m["new-domain"]?.takeIf { '.' in it && '/' !in it }?.let { d -> url = url.replace(Regex("^(https?://)[^/]+"), "$1$d") }
        val frag = when {
            m["fragmentation-enable"].let { it == "1" || it == "true" } -> (m["fragmentation-length"] ?: "100-200") + "," + (m["fragmentation-interval"] ?: "10-20")
            m["fragment"] != null -> m["fragment"]!!.split(',').filter { it.firstOrNull()?.isDigit() == true }.take(2).joinToString(",")
            else -> ""
        }
        fun ok(v: String?) = v.orEmpty().takeUnless { it == "0" }.orEmpty()
        val logo = listOf("profile-logo", "profile-logo-url").firstNotNullOfOrNull { k -> m[k]?.let(::text)?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } }
            ?: g.logo
        val brand = normalizeColor(m["profile-color"] ?: m["profile-brand"]) ?: g.brand
        val featured = when ((m["profile-featured"] ?: m["profile-vip"]).orEmpty().lowercase()) { "1", "true", "yes", "on" -> true; "0", "false", "no", "off" -> false; else -> g.featured }
        return g.copy(
            name = title.ifEmpty { file.orEmpty() }.ifEmpty { g.name }.take(48),
            url = url,
            upload = info["upload"] ?: 0, download = info["download"] ?: 0, total = info["total"] ?: 0,
            expire = (info["expire"] ?: 0).let { if (it > 100_000_000_000) it / 1000 else it },
            updateHours = m["profile-update-interval"]?.toDoubleOrNull()?.toInt()?.coerceIn(1, 720) ?: 0,
            support = ok(m["support-url"]), web = ok(m["profile-web-page-url"]),
            logo = logo.take(500), brand = brand, featured = featured,
            announce = text(m["announce"]).take(400), announceUrl = ok(m["announce-url"]),
            infoText = ok(text(m["sub-info-text"])), infoColor = ok(m["sub-info-color"]), infoButton = ok(text(m["sub-info-button-text"])), infoLink = ok(m["sub-info-button-link"]),
            renewLink = ok(m["sub-expire-button-link"]),
            fallbackUrl = m["fallback-url"]?.takeIf { it.startsWith("http") } ?: g.fallbackUrl,
            pingUrl = (m["check-url-via-proxy"] ?: m["test-url"]).orEmpty().takeIf { it.startsWith("http") }.orEmpty(),
            userAgent = m["change-user-agent"].orEmpty(),
            routing = if (r.routingOff) null else r.routing,
            appsMode = m["per-app-proxy-mode"].orEmpty().lowercase(),
            apps = (m["per-app-proxy-list-set"] ?: m["per-app-proxy-list"]).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            fragment = frag, updatedAt = now, error = "", skipped = r.skipped,
        )
    }

    fun cleanName(s: String) = s.trim().replace(Regex("\\.(txt|json|ya?ml)$", RegexOption.IGNORE_CASE), "")

    /** Цвет бренда из #RRGGBB, #RGB или RRGGBB → #RRGGBB. */
    fun normalizeColor(v: String?): String? {
        val s = v.orEmpty().trim().removePrefix("#")
        if (s.length == 3 && s.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return "#" + s.map { "$it$it" }.joinToString("")
        if (s.length == 6 && s.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return "#" + s.uppercase()
        return null
    }

    /** https://x/sub#Имя?fallback-url=… → (url, имя, запасной url) */
    fun splitSubUrl(raw: String): Triple<String, String, String> {
        val u = raw.trim(); val url = u.substringBefore('#'); val f = u.substringAfter('#', "")
        val fb = Regex("[?&]fallback-url=([^&]+)").find(f)?.groupValues?.get(1)?.let(::pct).orEmpty()
        val name = pct(f.substringBefore('?')).ifEmpty { url.substringAfter("://").substringBefore('/').removePrefix("www.").substringBefore(':') }
        return Triple(url, name, fb)
    }

    /** Любой текст (буфер, QR, deeplink) → что с ним делать. */
    sealed interface Import {
        data class Url(val url: String, val name: String, val fallback: String) : Import
        data class Servers(val list: List<Server>, val skipped: Int) : Import
        data class Routing(val routing: HappRouting) : Import
        data class Bad(val why: String) : Import
    }

    fun classify(raw: String): Import {
        var t = raw.trim()
        if (t.isEmpty()) return Import.Bad("Буфер пуст")
        if (Regex("^happ://crypt", RegexOption.IGNORE_CASE).containsMatchIn(t)) return Import.Bad("Это зашифрованная ссылка Happ: её открывает только сам Happ. Попросите у провайдера обычную ссылку на подписку.")
        if (t.startsWith("happ://routing/", true)) return parse(t, emptyMap(), LOCAL).routing?.let { Import.Routing(it) } ?: Import.Bad("Не удалось прочитать профиль маршрутов")
        for (p in listOf("laz://import/", "laz://add/", "hiddify://import/", "happ://add/", "v2raytun://import/", "streisand://import/")) if (t.startsWith(p, true)) t = t.substring(p.length).let { if (it.startsWith("http%3A", true) || it.startsWith("https%3A", true)) pct(it) else it }
        Regex("^(?:v2rayng|hiddify|laz|clash|sing-box|v2box)://(?:install-sub|install-config|import-remote-profile|install)/?\\?(.*)$", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val q = m.groupValues[1]; val u = Regex("(?:^|&)url=([^&#]+)").find(q)?.groupValues?.get(1)
            val n = Regex("(?:^|&)name=([^&#]+)").find(q)?.groupValues?.get(1) ?: q.substringAfter('#', "")
            if (u != null) t = pct(u).let { if (n.isNotEmpty() && '#' !in it) "$it#$n" else it }
        }
        if (Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t)) return splitSubUrl(t).let { Import.Url(it.first, it.second, it.third) }
        val r = parse(t, emptyMap(), LOCAL)
        if (r.servers.isNotEmpty()) return Import.Servers(r.servers, r.skipped)
        Regex("https?://\\S+").find(t)?.let { m -> return splitSubUrl(m.value).let { Import.Url(it.first, it.second, it.third) } }
        return Import.Bad(if (r.skipped > 0) "Этот протокол Xray не поддерживает" else "Не нашёл ни ссылки, ни серверов")
    }
}
