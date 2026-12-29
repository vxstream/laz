package app.laz.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

class AppInfo(val pkg: String, val label: String, val system: Boolean, val local: Boolean)

/**
 * Обход приложений. Свои для страны приложения (VK, Avito, Ozon, Госуслуги, банки…) выводим из туннеля
 * целиком через addDisallowedApplication: для них активной остаётся обычная сеть с родным IP.
 */
object Apps {
    /** Сверено с каталогом RuStore: почти всё местное живёт в «ru.», остальное перечислено явно. */
    private val RU_PREFIX = listOf("ru.", "su.", "com.vk.", "com.vkontakte.", "com.yandex.", "com.avito.", "com.wildberries.", "wildberries.", "travel.ozon.", "com.sberbank.", "com.sdkit.", "com.megafon.", "mtsit.", "limehd.ru.", "gpm.", "com.bssys.", "com.platfomni.", "com.taxsee.")
    private val RU_EXACT = """
        com.idamob.tinkoff.android logo.com.mbanking cb.ibank kz.mobisoft.strizh com.banksoyuz.artsofte modulbank.ru.app cz.bsc.rc com.bank.domrf.v2 com.idamobile.android.LockoBank com.openbank com.svoi.bank com.openwaygroup.ic.panda.poidem com.moex.finuslugi com.bankffin.portfolio
        com.allgoritm.youla com.lamoda.lite com.kazanexpress.ke_app goldapple.ru.goldapple.customers com.setka tech.jm com.logistic.sdek com.octopod.russianpost.client.android com.edadeal.android com.setinbox.game com.pinbonus2 com.warefly.checkscan
        com.icemobile.lenta.prod www.metro.com com.ru.dixy club.chizhik com.deliveryclub com.coolclever.app com.apegroup.mcdonaldsrussia com.mobilemedia.tanuki com.apteka.sklad com.farmlend.android com.erkafarm.ozerki
        com.carshering youdrive.today com.punicapp.whoosh com.citymobil com.taxipoehali com.maxim.internal com.gpn.azs com.tutu.app com.onetwotrip.onetwotrip pro.bacca.uralairlines by.advasoft.android.troika.app
        com.dartit.RTcabinet com.uip.gosuslugi2 com.fls.gosuslugispb com.kms.free com.ertelecom.domrutv com.spbtv.rosing com.sebbia.youdo com.sebbia.delivery
        com.uma.musicvk com.zvooq.openplay tv.okko.androidtv com.amdteka tv.ntvplus.app tv.lfstrm.smotreshka com.gsgroup.tricoloronline.mobile com.viju.android.app com.infolink.limeiptv
    """.split(Regex("\\s+")).filterTo(HashSet()) { it.isNotEmpty() }
    private val COUNTRY_PREFIX = mapOf(
        "BY" to listOf("by."), "KZ" to listOf("kz.", "com.kaspi", "com.halyk", "com.kolesa"), "UA" to listOf("ua.", "com.ftband.mono"), "UZ" to listOf("uz."), "AM" to listOf("am."), "GE" to listOf("ge."), "KG" to listOf("kg."),
        "TR" to listOf("tr."), "IR" to listOf("ir."), "CN" to listOf("cn.", "com.tencent.", "com.alibaba", "com.taobao", "com.baidu", "com.eg.android"),
    )

    fun isLocal(pkg: String, iso: String): Boolean = when (iso) {
        "RU" -> RU_PREFIX.any { pkg.startsWith(it) } || pkg in RU_EXACT
        else -> COUNTRY_PREFIX[iso].orEmpty().any { pkg.startsWith(it) }
    }

    /** Страна, чьи приложения считаем «своими»: из настроек, иначе где человек сейчас, иначе Россия. */
    fun homeIso(d: AppData) = when { d.settings.region != "auto" -> d.settings.region; COUNTRY_PREFIX.containsKey(d.home) -> d.home; else -> "RU" }

    fun installed(ctx: Context, iso: String): List<AppInfo> {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(PackageManager.MATCH_ALL).asSequence()
            .filter { it.packageName != ctx.packageName }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 || pm.getLaunchIntentForPackage(it.packageName) != null || isLocal(it.packageName, iso) }
            .map { AppInfo(it.packageName, runCatching { it.loadLabel(pm).toString() }.getOrDefault(it.packageName), it.flags and ApplicationInfo.FLAG_SYSTEM != 0, isLocal(it.packageName, iso)) }
            .sortedBy { it.label.lowercase() }.toList()
    }

    /** Итоговый список пакетов мимо туннеля (режим 1). Считается заново при каждом подключении — новые приложения подхватываются сами. */
    fun bypassed(ctx: Context, d: AppData): Set<String> {
        val s = d.settings
        if (s.appsMode != 1) return emptySet()
        val iso = homeIso(d)
        val auto = if (!s.autoRu) emptySet() else ctx.packageManager.getInstalledApplications(PackageManager.MATCH_ALL).map { it.packageName }.filter { isLocal(it, iso) }.toSet() - s.ruKeep
        val g = d.current?.let { d.group(it.group) }
        val prov = if (s.provider && g?.appsMode == "bypass") g.apps.toSet() - s.ruKeep else emptySet()
        return auto + s.bypass + prov
    }
}
