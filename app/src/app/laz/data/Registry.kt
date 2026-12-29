package app.laz.data

import app.laz.core.Core
import app.laz.core.FetchRequest
import app.laz.core.J
import kotlinx.serialization.Serializable

@Serializable data class Provider(val domain: String = "", val name: String = "", val color: String = "", val logo: String = "")
@Serializable data class ProviderFile(val providers: List<Provider> = emptyList())

/**
 * Реестр проверенных провайдеров лежит на GitHub (providers.json в репозитории приложения).
 * Подписка считается проверенной, только если её домен есть в реестре: заголовкам самой подписки
 * верить нельзя, их может подделать кто угодно.
 */
object Registry {
    const val URL = "https://raw.githubusercontent.com/vxstream/laz/main/providers.json"
    @Volatile private var cache: List<Provider> = emptyList()
    @Volatile private var at = 0L

    suspend fun load(force: Boolean = false): List<Provider> {
        if (!force && System.currentTimeMillis() - at < 3_600_000L) return cache
        val r = Core.fetch(FetchRequest(url = URL, timeout = 7000, headers = mapOf("Accept" to "application/json")))
        if (r.ok) runCatching { J.decodeFromString(ProviderFile.serializer(), r.body).providers }
            .onSuccess { cache = it; at = System.currentTimeMillis() }
        return cache
    }

    fun match(list: List<Provider>, g: Group): Provider? {
        val hosts = listOf(g.url, g.web, g.support).mapNotNull(::host).toSet()
        if (hosts.isEmpty()) return null
        return list.firstOrNull { p ->
            val d = p.domain.trim().lowercase().removePrefix("*.").trim('.')
            d.isNotEmpty() && hosts.any { h -> h == d || h.endsWith(".$d") }
        }
    }

    private fun host(u: String): String? = runCatching { java.net.URL(u).host?.lowercase() }.getOrNull()?.takeIf { it.isNotEmpty() }
}
