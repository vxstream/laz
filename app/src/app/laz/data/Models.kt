package app.laz.data

import kotlinx.serialization.Serializable

const val LOCAL = "local"

@Serializable data class Server(
    val id: String,
    val group: String,
    val name: String,
    /** vless · vmess · trojan · shadowsocks · hysteria2 · wireguard · socks · http · json */
    val proto: String,
    val host: String = "",
    val port: Int = 0,
    val transport: String = "",
    val security: String = "",
    /** outbound Xray, а для proto=json — полный конфиг провайдера */
    val outbound: String,
    val link: String = "",
    val desc: String = "",
    /** ISO-код страны из имени/флага; реальная страна выхода лежит в Ping.loc */
    val country: String = "",
    val insecure: Boolean = false,
    val starred: Boolean = false,
    val banner: String = "",
    val info: String = "",
)

@Serializable data class Group(
    val id: String,
    val name: String,
    val url: String = "",
    val customName: String = "",
    val collapsed: Boolean = false,
    val autoUpdate: Boolean = true,
    // ── из хедеров (Hiddify / Happ) ──
    val upload: Long = 0, val download: Long = 0, val total: Long = 0,
    val expire: Long = 0,
    val updateHours: Int = 0,
    val support: String = "", val web: String = "",
    val logo: String = "", val brand: String = "", val featured: Boolean = false,
    val announce: String = "", val announceUrl: String = "",
    val infoText: String = "", val infoColor: String = "", val infoButton: String = "", val infoLink: String = "",
    val renewLink: String = "",
    val fallbackUrl: String = "",
    val pingUrl: String = "",
    val userAgent: String = "",
    val headers: Map<String, String> = emptyMap(),
    val routing: HappRouting? = null,
    val appsMode: String = "", val apps: List<String> = emptyList(),
    val fragment: String = "",
    // ── служебное ──
    val updatedAt: Long = 0,
    val error: String = "",
    val skipped: Int = 0,
) {
    val title get() = customName.ifBlank { name }
    val used get() = upload + download
    val isLocal get() = id == LOCAL
}

/** Профиль маршрутизации Happ (happ://routing/onadd/{base64}). */
@Serializable data class HappRouting(
    val Name: String = "",
    val GlobalProxy: String = "true",
    val RemoteDNSType: String = "", val RemoteDNSDomain: String = "", val RemoteDNSIP: String = "",
    val DomesticDNSType: String = "", val DomesticDNSDomain: String = "", val DomesticDNSIP: String = "",
    val Geoipurl: String = "", val Geositeurl: String = "",
    val DnsHosts: Map<String, String> = emptyMap(),
    val DirectSites: List<String> = emptyList(), val DirectIp: List<String> = emptyList(),
    val ProxySites: List<String> = emptyList(), val ProxyIp: List<String> = emptyList(),
    val BlockSites: List<String> = emptyList(), val BlockIp: List<String> = emptyList(),
    val DomainStrategy: String = "IPIfNonMatch",
)

@Serializable data class Ping(
    /** 0 — неизвестно, 1 — проверяется, 2 — жив, 3 — мёртв */
    val state: Int = 0,
    val rtt: Int = 0, val full: Int = 0,
    val err: String = "", val at: Long = 0,
    val loc: String = "", val ip: String = "",
    val mbps: Double = 0.0,
) {
    companion object { const val NONE = 0; const val TEST = 1; const val OK = 2; const val DEAD = 3 }
}

@Serializable data class Settings(
    // оформление
    val theme: String = "laz", val customHue: Float = 285f, val style: String = "auto",
    val dark: Int = 0, val amoled: Boolean = false, val contrast: Float = 0f,
    val portal: String = "auto", val haptics: Boolean = true, val calm: Boolean = false,
    val fontScale: Float = 1f,
    val serverSize: Int = 1,
    // приложения: 0 — все через VPN, 1 — выбранные мимо, 2 — только выбранные
    val appsMode: Int = 1, val autoRu: Boolean = true,
    val bypass: Set<String> = emptySet(), val only: Set<String> = emptySet(), val ruKeep: Set<String> = emptySet(),
    // маршруты: 0 — всё в туннель, 1 — свои сайты напрямую, 2 — только заблокированное
    val routing: Int = 1, val region: String = "auto", val ads: Boolean = false, val lan: Boolean = true,
    val directSites: List<String> = emptyList(), val proxySites: List<String> = emptyList(), val blockSites: List<String> = emptyList(),
    val provider: Boolean = true,
    // соединение
    val dnsRemote: String = "https://1.1.1.1/dns-query", val dnsDirect: String = "localhost",
    val ipv6: Boolean = false, val mtu: Int = 1500, val blockQuic: Boolean = true, val sniffRemote: Boolean = false,
    val fragment: Int = 0, val fragLen: String = "100-200", val fragDelay: String = "10-20",
    val mux: Boolean = false, val hyUp: Int = 0, val hyDown: Int = 0, val strictTls: Boolean = false,
    val autoBest: Boolean = false, val failover: Boolean = true, val boot: Boolean = false, val netSwitch: Boolean = true,
    // пинг
    val pingFull: Boolean = false, val pingUrl: String = PING_URLS[0], val pingConc: Int = 32, val pingTimeout: Int = 4000,
    val pingOnOpen: Boolean = true, val geo: Boolean = true, val sort: Int = 0,
    // подписки
    val subAuto: Boolean = true, val subHours: Int = 12, val subOnOpen: Boolean = false, val ua: String = "laz", val hwid: Boolean = true,
    // флаги: emoji — как эмодзи в фигуре, square — ровная квадратная плитка
    val flagStyle: String = "emoji",
    // country — по определённой стране выхода, remark — флаг из названия сервера
    val flagSource: String = "country",
    // обучение на главном экране пройдено
    val tourDone: Boolean = false,
)

val PING_URLS = listOf(
    "http://cp.cloudflare.com/generate_204",
    "http://www.gstatic.com/generate_204",
    "https://www.gstatic.com/generate_204",
    "https://cp.cloudflare.com/generate_204",
)

@Serializable data class AppData(
    val groups: List<Group> = listOf(Group(LOCAL, "Мои серверы", autoUpdate = false)),
    val servers: List<Server> = emptyList(),
    val selected: String = "",
    val settings: Settings = Settings(),
    val home: String = "",
    val hwid: String = "",
) {
    val current: Server? get() = servers.firstOrNull { it.id == selected } ?: servers.firstOrNull()
    fun group(id: String) = groups.firstOrNull { it.id == id }
}
