package app.laz.data

import java.util.Locale

object Countries {
    private val RU = Locale.forLanguageTag("ru")
    fun name(iso: String): String = if (iso.length != 2) "" else when (iso) {
        "US" -> "США"; "GB" -> "Британия"; "AE" -> "ОАЭ"; "KR" -> "Южная Корея"; "HK" -> "Гонконг"; "T1" -> "Tor"
        else -> Locale("", iso).getDisplayCountry(RU).ifEmpty { iso }
    }
    fun flag(iso: String): String {
        if (iso.length != 2 || !iso.all { it in 'A'..'Z' }) return ""
        return String(Character.toChars(0x1F1E6 + (iso[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (iso[1] - 'A')))
    }

    private val flagRe = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}")
    fun stripFlag(s: String) = s.replace(flagRe, "").trim().trimStart('|', '-', '·', '—', ' ').ifEmpty { s.trim() }

    /** страна по имени сервера: флаг → слово → двухбуквенный код */
    fun detect(name: String, host: String = ""): String {
        flagRe.find(name)?.let {
            val cps = it.value.codePoints().toArray()
            return "" + ('A' + (cps[0] - 0x1F1E6)) + ('A' + (cps[1] - 0x1F1E6))
        }
        val low = name.lowercase()
        for ((iso, keys) in words) if (keys.any { low.contains(it) }) return iso
        Regex("(?<![A-Za-z])([A-Z]{2})(?![A-Za-z])").findAll(name).map { it.value }.map { if (it == "UK") "GB" else it }
            .firstOrNull { it in known }?.let { return it }
        val h = host.lowercase()
        Regex("(?:^|[.\\-])([a-z]{2})\\d{0,3}(?=[.\\-])").find(h)?.groupValues?.get(1)?.uppercase()?.let { if (it in known && it !in setOf("GO", "MY", "IN", "ME", "IS", "NO", "TO", "CC")) return if (it == "UK") "GB" else it }
        return ""
    }

    private val words = linkedMapOf(
        "NL" to listOf("нидерланд", "голланд", "амстердам", "netherlands", "amsterdam", "holland"),
        "DE" to listOf("герман", "франкфурт", "берлин", "germany", "frankfurt", "berlin", "nuremberg", "falkenstein"),
        "FI" to listOf("финлянд", "хельсинки", "finland", "helsinki"), "SE" to listOf("швец", "стокгольм", "sweden", "stockholm"),
        "US" to listOf("сша", "америк", "нью-йорк", "united states", "usa", "new york", "los angeles", "miami", "chicago", "dallas", "seattle"),
        "GB" to listOf("британ", "англи", "лондон", "united kingdom", "london", "england"), "FR" to listOf("франци", "париж", "france", "paris"),
        "PL" to listOf("польш", "варшав", "poland", "warsaw"), "LV" to listOf("латви", "рига", "latvia", "riga"), "LT" to listOf("литв", "вильнюс", "lithuania", "vilnius"),
        "EE" to listOf("эстони", "таллин", "estonia", "tallinn"), "TR" to listOf("турци", "стамбул", "turkey", "türkiye", "istanbul"),
        "KZ" to listOf("казахстан", "алматы", "астана", "kazakhstan", "almaty"), "RU" to listOf("росси", "москв", "петербург", "russia", "moscow"),
        "JP" to listOf("япони", "токио", "japan", "tokyo", "osaka"), "SG" to listOf("сингапур", "singapore"), "HK" to listOf("гонконг", "hong kong", "hongkong"),
        "CH" to listOf("швейцар", "цюрих", "switzerland", "zurich"), "AT" to listOf("австри", "вена ", "austria", "vienna"), "CZ" to listOf("чехи", "прага", "czech", "prague"),
        "ES" to listOf("испани", "мадрид", "spain", "madrid"), "IT" to listOf("итали", "милан", "italy", "milan"), "RO" to listOf("румын", "romania", "bucharest"),
        "BG" to listOf("болгар", "bulgaria", "sofia"), "HU" to listOf("венгри", "будапешт", "hungary", "budapest"), "MD" to listOf("молдов", "moldova"),
        "UA" to listOf("украин", "киев", "ukraine", "kyiv"), "BY" to listOf("беларус", "минск", "belarus", "minsk"), "GE" to listOf("грузи", "тбилиси", "tbilisi"),
        "AM" to listOf("армени", "ереван", "armenia", "yerevan"), "AE" to listOf("оаэ", "эмират", "дубай", "emirates", "dubai"), "IL" to listOf("израил", "israel", "tel aviv"),
        "CA" to listOf("канад", "торонто", "canada", "toronto", "montreal"), "NO" to listOf("норвег", "осло", "norway", "oslo"), "DK" to listOf("дани", "копенгаген", "denmark", "copenhagen"),
        "IN" to listOf("инди", "мумбаи", "india", "mumbai"), "KR" to listOf("коре", "сеул", "korea", "seoul"), "TW" to listOf("тайван", "taiwan"), "BR" to listOf("бразил", "brazil"),
        "AU" to listOf("австрали", "сидней", "australia", "sydney"), "IE" to listOf("ирланди", "дублин", "ireland", "dublin"), "BE" to listOf("бельги", "belgium", "brussels"),
        "LU" to listOf("люксембург", "luxembourg"), "PT" to listOf("португал", "portugal", "lisbon"), "GR" to listOf("греци", "greece", "athens"), "RS" to listOf("серби", "белград", "serbia", "belgrade"),
        "CY" to listOf("кипр", "cyprus"), "IS" to listOf("исланди", "iceland"), "UZ" to listOf("узбекистан", "ташкент", "uzbekistan"), "KG" to listOf("киргиз", "кыргыз", "kyrgyz"),
        "AR" to listOf("аргентин", "argentina"), "MX" to listOf("мексик", "mexico"), "ZA" to listOf("юар", "south africa"), "VN" to listOf("вьетнам", "vietnam"), "TH" to listOf("таиланд", "thailand", "bangkok"),
        "ID" to listOf("индонези", "indonesia"), "MY" to listOf("малайзи", "malaysia"), "SK" to listOf("словаки", "slovakia"), "SI" to listOf("словени", "slovenia"), "HR" to listOf("хорвати", "croatia"), "AL" to listOf("албани", "albania"),
    )
    private val known by lazy { Locale.getISOCountries().toHashSet().apply { add("UK") } }
}
