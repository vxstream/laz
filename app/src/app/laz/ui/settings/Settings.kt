package app.laz.ui.settings

import android.content.Intent
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import app.laz.core.Core
import app.laz.core.LogLine
import app.laz.data.*
import app.laz.ui.*
import app.laz.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Page(val title: String) { Look("Оформление"), Apps("Приложения"), Routes("Маршруты"), Net("Соединение"), Ping("Пинг"), Subs("Подписки"), Log("Журнал"), About("О приложении") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SettingsRoot(d: AppData, open: (Page) -> Unit) {
    val s = d.settings; val c = MaterialTheme.colorScheme; val M = MaterialShapes
    val theme = when (s.theme) { "system" -> "Система"; "custom" -> "Свой цвет"; else -> THEMES.firstOrNull { it.id == s.theme }?.title ?: "Лаз" }
    class E(val p: Page, val i: ImageVector, val sh: RoundedPolygon, val bg: Color, val fg: Color, val sub: String)
    val g1 = listOf(
        E(Page.Look, Ico.Palette, M.Flower, c.tertiaryContainer, c.onTertiaryContainer, theme + when (s.dark) { 1 -> ", светлая"; 2 -> if (s.amoled) ", чёрная" else ", тёмная"; else -> ", как в системе" }),
        E(Page.Apps, Ico.Apps, M.Cookie4Sided, c.primaryContainer, c.onPrimaryContainer, when (s.appsMode) { 0 -> "Все через VPN"; 1 -> if (s.autoRu) "Местные сами идут мимо VPN" else "Выбранные мимо VPN"; else -> "Только выбранные через VPN" }),
        E(Page.Routes, Ico.AltRoute, M.Cookie6Sided, c.secondaryContainer, c.onSecondaryContainer, when (s.routing) { 0 -> "Всё через VPN"; 1 -> "Местные сайты напрямую"; else -> "Через VPN только заблокированное" }),
    )
    val g2 = listOf(
        E(Page.Net, Ico.Hub, M.Clover8Leaf, c.secondaryContainer, c.onSecondaryContainer, if (s.failover) "Сам меняет сервер, если тот пропал" else "Автозамена сервера выключена"),
        E(Page.Ping, Ico.Speed, M.Sunny, c.tertiaryContainer, c.onTertiaryContainer, "Через прокси, ${s.pingConc} ${Repo.plural(s.pingConc, "сервер", "сервера", "серверов")} сразу"),
        E(Page.Subs, Ico.DynamicFeed, M.Cookie9Sided, c.primaryContainer, c.onPrimaryContainer, if (s.subAuto) "Обновляются сами" else "Обновляются вручную"),
    )
    val g3 = listOf(E(Page.Log, Ico.Terminal, M.Pentagon, c.surfaceContainerHighest, c.onSurfaceVariant, "Что происходит внутри ядра"), E(Page.About, Ico.Info, M.Circle, c.surfaceContainerHighest, c.onSurfaceVariant, "Лаз ${Repo.VERSION}"))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Настройки", Modifier.padding(top = 14.dp, bottom = 18.dp, start = 4.dp), style = MaterialTheme.typography.headlineMedium)
        for (g in listOf(g1, g2, g3)) {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                g.forEachIndexed { i, e -> SegmentedListItem(onClick = { open(e.p) }, modifier = Modifier.tvFocusRing(), shapes = ListItemDefaults.segmentedShapes(i, g.size), colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainer),
                    leadingContent = { Blob(e.i, e.sh, e.bg, e.fg, 46.dp) }, supportingContent = { Text(e.sub, style = MaterialTheme.typography.bodyMedium) }) { Text(e.p.title, style = MaterialTheme.typography.titleMedium) } }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable fun PageHost(p: Page, d: AppData, back: () -> Unit) {
    // focusable: первый фокус достаётся шапке, а не полю ввода, и клавиатура не выскакивает
    Column(Modifier.fillMaxSize().focusable()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.ArrowBack, "Назад") }
            Text(p.title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall)
        }
        when (p) { Page.Look -> LookPage(d.settings); Page.Apps -> AppsPage(d); Page.Routes -> RoutesPage(d); Page.Net -> NetPage(d.settings); Page.Ping -> PingPage(d.settings); Page.Subs -> SubsPage(d); Page.Log -> LogPage(); Page.About -> AboutPage() }
    }
}

// ── кирпичики ──
@Composable private fun Body(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(bottom = 32.dp), content = content)
@Composable private fun Head(t: String) = Text(t, Modifier.padding(start = 4.dp, top = 22.dp, bottom = 10.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
@Composable private fun Hint(t: String) = Text(t, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
@Composable private fun Pack(vararg rows: (@Composable (ListItemShapes) -> Unit)?) = Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) { val r = rows.filterNotNull(); r.forEachIndexed { i, f -> f(ListItemDefaults.segmentedShapes(i, r.size)) } }
@Composable private fun Sw(sh: ListItemShapes, t: String, sub: String = "", on: Boolean, set: (Boolean) -> Unit) {
    val tap = rememberTap(); val go = { v: Boolean -> tap(if (v) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); set(v) }
    SegmentedListItem(onClick = { go(!on) }, modifier = Modifier.tvFocusRing(), shapes = sh, verticalAlignment = Alignment.CenterVertically, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        supportingContent = if (sub.isEmpty()) null else { { Text(sub, style = MaterialTheme.typography.bodySmall) } },
        trailingContent = { Switch(on, go, modifier = Modifier.tvFocusRing(), thumbContent = { AnimatedContent(on, transitionSpec = { scaleIn(spring(.5f, 500f)) togetherWith scaleOut() }, label = "th") { Ic(if (it) Ico.Check else Ico.Close, size = 16.dp) } }) }) { Text(t, style = MaterialTheme.typography.titleMedium) }
}
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun <T> Seg(items: List<Pair<T, String>>, cur: T, icons: List<ImageVector>? = null, set: (T) -> Unit) {
    val tap = rememberTap()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        items.forEachIndexed { i, (v, t) ->
            ToggleButton(v == cur, { tap(HapticFeedbackType.SegmentTick); set(v) }, Modifier.weight(1f).tvFocusRing().heightIn(min = 52.dp), contentPadding = PaddingValues(horizontal = 8.dp),
                shapes = when (i) { 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes(); items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes(); else -> ButtonGroupDefaults.connectedMiddleButtonShapes() }) {
                if (icons != null) { Ic(icons[i], size = 18.dp); Spacer(Modifier.width(6.dp)) }
                Text(t, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
@Composable private fun Pick(sh: ListItemShapes, t: String, sub: String, on: Boolean, set: () -> Unit) { val tap = rememberTap()
    SegmentedListItem(selected = on, onClick = { tap(HapticFeedbackType.SegmentTick); set() }, modifier = Modifier.tvFocusRing(), shapes = sh, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
        leadingContent = { RadioButton(on, null) }, supportingContent = if (sub.isEmpty()) null else { { Text(sub, style = MaterialTheme.typography.bodySmall) } }) { Text(t, style = MaterialTheme.typography.titleMedium) } }
@Composable private fun Field(t: String, v: String, hint: String = "", num: Boolean = false, m: Modifier = Modifier, set: (String) -> Unit) {
    var x by remember(v) { mutableStateOf(v) }
    val done = { if (x.trim() != v) set(x.trim()) }
    OutlinedTextField(x, { x = it }, m.fillMaxWidth().padding(top = 8.dp).tvFocusRing(), label = { Text(t) }, singleLine = true, shape = CircleShapeBig, supportingText = if (hint.isEmpty()) null else { { Text(hint) } },
        trailingIcon = { AnimatedVisibility(x.trim() != v, enter = scaleIn(spring(.5f, 400f)), exit = scaleOut()) { IconButton(done, modifier = Modifier.tvFocusRing()) { Ic(Ico.Check, "Сохранить") } } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = if (num) KeyboardType.Number else KeyboardType.Uri), keyboardActions = KeyboardActions(onDone = { done(); defaultKeyboardAction(ImeAction.Done) }))
}
@Composable private fun Sld(t: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int, label: (Float) -> String, set: (Float) -> Unit) {
    var x by remember(v) { mutableFloatStateOf(v) }; val tap = rememberTap()
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row { Text(t, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(label(x), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        Slider(x, { if (steps > 0 && it != x) tap(HapticFeedbackType.SegmentFrequentTick); x = it }, modifier = Modifier.tvFocusRing(), valueRange = range, steps = steps, onValueChangeFinished = { set(x) })
    }
}

// ── оформление ──
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable private fun LookPage(s: Settings) = Body {
    val reveal = LocalReveal.current; val dark = isDark(s); val c = MaterialTheme.colorScheme; val tap = rememberTap()
    fun set(at: Offset, f: (Settings) -> Settings) { reveal(at) { Repo.settings(f) } }
    val all = (if (canDynamic) listOf(Look("system", "Система", 0, com.materialkolor.dynamiccolor.Variant.TONAL_SPOT)) else emptyList()) + THEMES + Look("custom", "Свой цвет", 0, com.materialkolor.dynamiccolor.Variant.VIBRANT)
    BoxWithConstraints { val n = (maxWidth / 84.dp).toInt().coerceIn(4, 9)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { all.chunked(n).forEach { row -> Row(Modifier.fillMaxWidth()) {
            row.forEach { l -> Swatch(l, s.theme == l.id, rememberScheme(s.copy(theme = l.id), dark), Modifier.weight(1f)) { at -> tap(HapticFeedbackType.ToggleOn); set(at) { it.copy(theme = l.id) } } }
            repeat(n - row.size) { Spacer(Modifier.weight(1f)) }
        } } }
    }
    AnimatedVisibility(s.theme == "custom") { Column { Spacer(Modifier.height(14.dp)); HueSlider(s.customHue) { h -> Repo.settings { it.copy(customHue = h) } } } }
    Head("Свет")
    var at by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.onGloballyPositioned { at = it.boundsInRoot().center }) { Seg(listOf(0 to "Как в системе", 1 to "Светлая", 2 to "Тёмная"), s.dark) { v -> set(at) { it.copy(dark = v) } } }
    Spacer(Modifier.height(10.dp))
    Pack({ Sw(it, "Чёрный фон", "Для OLED-экранов, в тёмной теме", s.amoled) { v -> set(at) { x -> x.copy(amoled = v) } } })
    Head("Характер цвета")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { STYLES.forEach { (k, t) -> FilterChip(s.style == k, { tap(HapticFeedbackType.SegmentTick); Repo.settings { it.copy(style = k) } }, { Text(t) }, modifier = Modifier.tvFocusRing(), leadingIcon = if (s.style == k) { { Ic(Ico.Check, size = 18.dp) } } else null) } }
    Spacer(Modifier.height(8.dp))
    Sld("Контраст", s.contrast, 0f..1f, 3, { when { it < .1f -> "обычный"; it < .6f -> "выше"; else -> "высокий" } }) { v -> Repo.settings { it.copy(contrast = v) } }
    Head("Текст")
    Sld("Размер шрифта", s.fontScale.coerceIn(.8f, 1.2f), .8f..1.2f, 3, { "${(it * 100).toInt()}%" }) { v -> Repo.settings { it.copy(fontScale = v) } }
    Head("Карточки серверов")
    Seg(listOf(0 to "Мелкие", 1 to "Обычные", 2 to "Крупные"), s.serverSize.coerceIn(0, 2)) { v -> Repo.settings { it.copy(serverSize = v) } }
    Hint("В крупных карточках JSON-конфигов дополнительно показываются описание, информация и баннер из meta.")
    Head("Форма лаза")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf(Triple("auto", "Каждый раз разная", MaterialShapes.Cookie9Sided)) + PORTALS).forEach { (k, t, sh) ->
            val on = s.portal == k; val r by animateFloatAsState(if (on) 40f else 0f, spring(.4f, 200f), label = "r"); val z by animateFloatAsState(if (on) 1.08f else .9f, spring(.4f, 300f), label = "z")
            Box(Modifier.size(58.dp).clip(CircleShape).clickable(onClickLabel = t) { tap(HapticFeedbackType.SegmentTick); Repo.settings { it.copy(portal = k) } }.tvFocusRing(), Alignment.Center) {
                Box(Modifier.size(46.dp).scale(z).rotate(r).clip(sh.toShape()).background(if (on) c.primary else c.surfaceContainerHighest)); if (k == "auto") Ic(Ico.AutoAwesome, t, tint = if (on) c.onPrimary else c.onSurfaceVariant, size = 20.dp)
            }
        }
    }
    Head("Ощущения")
    Pack({ Sw(it, "Вибрация", "Лёгкий отклик на нажатия", s.haptics) { v -> Repo.settings { x -> x.copy(haptics = v) } } }, { Sw(it, "Меньше движения", "Без вращения и перелётов", s.calm) { v -> Repo.settings { x -> x.copy(calm = v) } } })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun Swatch(l: Look, on: Boolean, sc: ColorScheme, m: Modifier, click: (Offset) -> Unit) {
    var at by remember { mutableStateOf(Offset.Zero) }
    val turn by animateFloatAsState(if (on) 60f else 0f, spring(.45f, 160f), label = "t"); val z by animateFloatAsState(if (on) 1f else .86f, spring(.42f, 300f), label = "z")
    Column(m.clip(MaterialTheme.shapes.medium).clickable(onClickLabel = l.title) { click(at) }.tvFocusRing().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(60.dp).onGloballyPositioned { at = it.boundsInRoot().center }, Alignment.Center) {
            Box(Modifier.size(60.dp).scale(z).rotate(turn).clip((if (on) MaterialShapes.Cookie9Sided else MaterialShapes.Circle).toShape()).background(sc.primary))
            Box(Modifier.size(38.dp).scale(z).rotate(-turn).clip((if (on) MaterialShapes.Cookie9Sided else MaterialShapes.Circle).toShape()).background(sc.primaryContainer))
            Box(Modifier.size(18.dp).scale(z).clip(CircleShape).background(sc.tertiary))
            if (on) Ic(Ico.Check, tint = sc.onTertiary, size = 14.dp)
        }
        Spacer(Modifier.height(6.dp)); Text(l.title, style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun HueSlider(h: Float, set: (Float) -> Unit) {
    val cols = remember { (0..12).map { Color(hueSeed(it * 30f)) } }
    val st = remember { SliderState(h, trackRange = 0f..360f) }
    Slider(st, { st.value = it; set(it) }, modifier = Modifier.tvFocusRing(), track = { Box(Modifier.fillMaxWidth().height(28.dp).clip(CircleShape).background(Brush.horizontalGradient(cols))) },
        thumb = { Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(5.dp).clip(CircleShape).background(Color(hueSeed(h)))) })
}

// ── приложения ──
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun AppsPage(d: AppData) {
    val s = d.settings; val ctx = LocalContext.current; val c = MaterialTheme.colorScheme; val tap = rememberTap(); val iso = Apps.homeIso(d)
    val apps by produceState<List<AppInfo>?>(null, iso) { value = withContext(Dispatchers.IO) { runCatching { Apps.installed(ctx, iso) }.getOrDefault(emptyList()) } }
    var q by remember { mutableStateOf("") }; val st = rememberLazyListState()
    fun on(a: AppInfo) = if (s.appsMode == 2) a.pkg in s.only else a.pkg in s.bypass || (s.autoRu && a.local && a.pkg !in s.ruKeep)
    // порядок фиксируем при входе, чтобы строки не прыгали под пальцем
    val order = remember(apps, s.appsMode, s.autoRu) { apps.orEmpty().sortedWith(compareBy({ !on(it) }, { it.system })) }
    val list = order.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), st, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        item("mode") { Column {
            Seg(listOf(0 to "Все через VPN", 1 to "Выбранные мимо", 2 to "Только выбранные"), s.appsMode) { v -> Repo.settings { it.copy(appsMode = v) } }
            Hint(when (s.appsMode) { 0 -> "Весь телефон ходит через VPN. VK, Ozon и банки могут не пустить."; 1 -> "Отмеченные приложения выходят из туннеля полностью: у них обычная сеть, ваш настоящий адрес и никаких признаков VPN у соединения."; else -> if (s.only.isEmpty()) "Отметьте приложения, которым нужен VPN. Пока никто не отмечен, через него идёт весь телефон." else "Через VPN идут только отмеченные, остальные работают как без него." })
            AnimatedVisibility(s.appsMode == 1) { Column { Spacer(Modifier.height(12.dp))
                val n = apps.orEmpty().count { it.local }
                Pack({ Sw(it, "Местные приложения сами", (if (iso == "RU") "VK, Авито, Ozon, WB, Госуслуги, банки, Яндекс" else Countries.name(iso)) + ". Нашлось: $n. Новые подхватятся после установки", s.autoRu) { v -> Repo.settings { x -> x.copy(autoRu = v) } } })
                Hint("Если приложение всё равно замечает VPN, оно смотрит на список сетей телефона. Тогда поможет «Пауза» в уведомлении: VPN выключится на 5 минут и вернётся сам.")
            } }
            AnimatedVisibility(s.appsMode != 0) { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 12.dp), placeholder = { Text("Найти приложение") }, singleLine = true, shape = CircleShapeBig, leadingIcon = { Ic(Ico.Search) }, trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }, modifier = Modifier.tvFocusRing()) { Ic(Ico.Close, "Очистить") } }) }
        } }
        if (s.appsMode != 0) { if (apps == null) item("load") { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) } }
        items(list.size, { list[it].pkg }) { i -> val a = list[i]; val v = on(a)
            val flip = { tap(if (v) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); Repo.settings { x -> when {
                x.appsMode == 2 -> x.copy(only = if (v) x.only - a.pkg else x.only + a.pkg)
                a.local && x.autoRu -> if (v) x.copy(ruKeep = x.ruKeep + a.pkg, bypass = x.bypass - a.pkg) else x.copy(ruKeep = x.ruKeep - a.pkg)
                else -> x.copy(bypass = if (v) x.bypass - a.pkg else x.bypass + a.pkg) } } }
            SegmentedListItem(onClick = flip, shapes = ListItemDefaults.segmentedShapes(i, list.size), modifier = Modifier.animateItem().tvFocusRing(), colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainer), leadingContent = { AppIcon(a.pkg, 42.dp) },
                supportingContent = { Text(if (s.appsMode == 1 && a.local && s.autoRu) if (v) "Местное, идёт мимо VPN" else "Местное, оставлено в VPN" else a.pkg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }, trailingContent = { Switch(v, { flip() }, modifier = Modifier.tvFocusRing()) }) { Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } }
    }
}

// ── маршруты ──
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun RoutesPage(d: AppData) = Body {
    val s = d.settings; val home = d.home; val reg = Config.region(s, home); val sc = rememberCoroutineScope()
    Pack({ Pick(it, "Всё через VPN", "Кроме приложений, которые идут мимо", s.routing == 0) { Repo.settings { x -> x.copy(routing = 0) } } },
        { Pick(it, "Местные сайты напрямую", if (reg != null) "${Countries.name(reg.iso)}: быстрее и без лишних проверок" else "Для вашей страны правил нет, выберите её ниже", s.routing == 1) { Repo.settings { x -> x.copy(routing = 1) } } },
        { Pick(it, "Через VPN только заблокированное", "YouTube, Discord, Instagram, Telegram и сайты из списков блокировок в России", s.routing == 2) { Repo.settings { x -> x.copy(routing = 2) } } })
    AnimatedVisibility(s.routing == 1) { Column { Head("Моя страна"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(s.region == "auto", { Repo.settings { it.copy(region = "auto") } }, { Text("Сама: ${Countries.name(home).ifEmpty { "не определена" }}") }, modifier = Modifier.tvFocusRing())
        Config.REGIONS.forEach { r -> FilterChip(s.region == r.iso, { Repo.settings { it.copy(region = r.iso) } }, { Text(Countries.flag(r.iso) + " " + Countries.name(r.iso)) }, modifier = Modifier.tvFocusRing()) } } } }
    Head("Дополнительно")
    Pack({ Sw(it, "Блокировать рекламу", "Известные рекламные и следящие домены", s.ads) { v -> Repo.settings { x -> x.copy(ads = v) } } },
        { Sw(it, "Домашняя сеть напрямую", "Роутер, принтер, телевизор, колонки", s.lan) { v -> Repo.settings { x -> x.copy(lan = v) } } },
        { Sw(it, "Правила провайдера", "Маршруты, приложения и DNS, которые прислала подписка", s.provider) { v -> Repo.settings { x -> x.copy(provider = v) } } })
    Head("Свои списки")
    @Composable fun lst(t: String, v: List<String>, set: (Settings, List<String>) -> Settings) { var x by remember(v) { mutableStateOf(v.joinToString("\n")) }; val now = x.lines().map { it.trim() }.filter { it.isNotEmpty() }
        OutlinedTextField(x, { x = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(t) }, minLines = 2, maxLines = 7, shape = MaterialTheme.shapes.medium, trailingIcon = { AnimatedVisibility(now != v, enter = scaleIn(spring(.5f, 400f)), exit = scaleOut()) { IconButton({ Repo.settings { set(it, now) } }, modifier = Modifier.tvFocusRing()) { Ic(Ico.Check, "Сохранить") } } }) }
    lst("Напрямую", s.directSites) { a, b -> a.copy(directSites = b) }; lst("Через VPN", s.proxySites) { a, b -> a.copy(proxySites = b) }; lst("Не открывать", s.blockSites) { a, b -> a.copy(blockSites = b) }
    Hint("По одному в строке: example.com, 10.1.0.0/16, geosite:netflix или geoip:de. Свои списки важнее остальных правил.")
    Head("Базы адресов")
    val busy by Repo.geoBusy.collectAsState()
    FilledTonalButton({ sc.launch { Repo.downloadGeo() } }, ButtonDefaults.shapes(), Modifier.fillMaxWidth().height(54.dp).tvFocusRing(), enabled = !busy) { if (busy) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp); Spacer(Modifier.width(10.dp)); Text("Скачиваю") } else { Ic(Ico.CloudDownload, size = 20.dp); Spacer(Modifier.width(10.dp)); Text("Скачать полные базы") } }
    Hint("Встроенных баз хватает для правил выше. Полные (около 30 МБ) нужны, только если вы пишете свои правила geosite и geoip.")
}

// ── соединение ──
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun NetPage(s: Settings) = Body {
    val ctx = LocalContext.current
    Head("Надёжность")
    Pack({ Sw(it, "Менять пропавший сервер", "Следит за связью и сам уходит на живой сервер", s.failover) { v -> Repo.settings { x -> x.copy(failover = v) } } },
        { Sw(it, "Начинать с самого быстрого", "Перед подключением проверяет всю подписку", s.autoBest) { v -> Repo.settings { x -> x.copy(autoBest = v) } } },
        { Sw(it, "Переживать смену сети", "Wi-Fi и мобильная сеть меняются без обрыва VPN", s.netSwitch) { v -> Repo.settings { x -> x.copy(netSwitch = v) } } },
        { Sw(it, "Включать после перезагрузки", "", s.boot) { v -> Repo.settings { x -> x.copy(boot = v) } } })
    Spacer(Modifier.height(10.dp))
    FilledTonalButton({ runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) } }, ButtonDefaults.shapes(), Modifier.fillMaxWidth().height(54.dp).tvFocusRing()) { Ic(Ico.VpnLock, size = 20.dp); Spacer(Modifier.width(10.dp)); Text("Постоянный VPN в настройках Android") }
    Head("Обход блокировок")
    Seg(listOf(0 to "Дробить, если не пускает", 1 to "Дробить всегда", 2 to "Не дробить"), s.fragment) { v -> Repo.settings { it.copy(fragment = v) } }
    Hint("Первый пакет TLS режется на куски, и фильтру сложнее узнать соединение. К Hysteria 2 не применяется.")
    AnimatedVisibility(s.fragment != 2) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field("Размер, байт", s.fragLen, m = Modifier.weight(1f)) { v -> if (rng(v)) Repo.settings { it.copy(fragLen = v) } else Repo.say("Нужно число или диапазон: 50-100") }; Field("Пауза, мс", s.fragDelay, m = Modifier.weight(1f)) { v -> if (rng(v)) Repo.settings { it.copy(fragDelay = v) } else Repo.say("Нужно число или диапазон: 10-20") } } }
    Head("Скорость")
    Pack({ Sw(it, "Отключить QUIC для сайтов", "Через TCP-серверы видео и сайты грузятся ровнее. На Hysteria 2 не влияет", s.blockQuic) { v -> Repo.settings { x -> x.copy(blockQuic = v) } } }, { Sw(it, "Mux", "Много соединений в одном. Помогает на плохой сети, но не с каждым сервером", s.mux) { v -> Repo.settings { x -> x.copy(mux = v) } } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field("Hysteria: приём, Мбит/с", if (s.hyDown > 0) "${s.hyDown}" else "", num = true, m = Modifier.weight(1f)) { v -> Repo.settings { it.copy(hyDown = v.toIntOrNull()?.coerceIn(0, 10000) ?: 0) } }; Field("Отдача, Мбит/с", if (s.hyUp > 0) "${s.hyUp}" else "", num = true, m = Modifier.weight(1f)) { v -> Repo.settings { it.copy(hyUp = v.toIntOrNull()?.coerceIn(0, 10000) ?: 0) } } }
    Hint("Укажите скорость своего тарифа, и Hysteria 2 займёт канал целиком (Brutal). Пусто: скорость подбирается сама (BBR).")
    Head("DNS")
    Field("Через VPN", s.dnsRemote, "https://…, tcp://… или адрес") { v -> Repo.settings { it.copy(dnsRemote = v.ifEmpty { "https://1.1.1.1/dns-query" }) } }
    Field("Для местных сайтов", s.dnsDirect, "localhost: DNS вашей сети") { v -> Repo.settings { it.copy(dnsDirect = v.ifEmpty { "localhost" }) } }
    Head("Тонкости")
    Pack({ Sw(it, "IPv6", "Включайте, если сервер его поддерживает", s.ipv6) { v -> Repo.settings { x -> x.copy(ipv6 = v) } } },
        { Sw(it, "Имена сайтов определяет сервер", "Помогает, если сайты открываются не для той страны", s.sniffRemote) { v -> Repo.settings { x -> x.copy(sniffRemote = v) } } },
        { Sw(it, "Строго проверять сертификаты", "Не подключаться к серверам с пометкой insecure", s.strictTls) { v -> Repo.settings { x -> x.copy(strictTls = v) } } })
    Field("MTU", "${s.mtu}", "От 1280 до 9000", true) { v -> Repo.settings { it.copy(mtu = v.toIntOrNull()?.coerceIn(1280, 9000) ?: 1500) } }
}
private fun rng(v: String) = Regex("\\d{1,4}(-\\d{1,4})?").matches(v)

// ── пинг ──
@Composable private fun PingPage(s: Settings) = Body {
    Text("Через каждый сервер уходит настоящий запрос в интернет, поэтому зелёное число значит, что сервер действительно работает.", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Head("Что показывать")
    Seg(listOf(false to "Задержку", true to "С рукопожатием"), s.pingFull) { v -> Repo.settings { it.copy(pingFull = v) } }
    Hint(if (s.pingFull) "Время первого ответа вместе с установкой соединения." else "Время запроса и ответа по уже открытому каналу: так сервер ощущается в работе.")
    Head("Темп")
    Sld("Серверов сразу", s.pingConc.toFloat(), 8f..64f, 6, { "${it.toInt()}" }) { v -> Repo.settings { it.copy(pingConc = v.toInt()) } }
    Spacer(Modifier.height(8.dp)); Sld("Ждать ответа", s.pingTimeout / 1000f, 2f..10f, 7, { "${it.toInt()} с" }) { v -> Repo.settings { it.copy(pingTimeout = v.toInt() * 1000) } }
    Hint("При сбое проверяются другие адреса и, для JSON-профиля, все proxy-серверы внутри него.")
    Head("Куда идёт запрос")
    Pack(*PING_URLS.map { u -> @Composable { sh: ListItemShapes -> Pick(sh, u.substringAfter("://").substringBefore('/') + if (u.startsWith("https")) ", HTTPS" else "", "", s.pingUrl == u) { Repo.settings { it.copy(pingUrl = u) } } } }.toTypedArray())
    Head("Заодно")
    Pack({ Sw(it, "Узнавать страну сервера", "В фоне, тем же соединением, что и пинг", s.geo) { v -> Repo.settings { x -> x.copy(geo = v) } } }, { Sw(it, "Проверять после обновления подписки", "", s.pingOnOpen) { v -> Repo.settings { x -> x.copy(pingOnOpen = v) } } })
}

// ── подписки ──
@Composable private fun SubsPage(d: AppData) = Body {
    val s = d.settings; val clip = LocalClipboardManager.current
    Pack({ Sw(it, "Обновлять самостоятельно", "Если провайдер прислал свой срок, действует он", s.subAuto) { v -> Repo.settings { x -> x.copy(subAuto = v) } } }, { Sw(it, "Обновлять при запуске", "", s.subOnOpen) { v -> Repo.settings { x -> x.copy(subOnOpen = v) } } })
    AnimatedVisibility(s.subAuto) { Column { Spacer(Modifier.height(8.dp)); Sld("Раз в", s.subHours.toFloat(), 1f..48f, 0, { "${it.toInt()} ч" }) { v -> Repo.settings { it.copy(subHours = v.toInt()) } } } }
    Hint("Если сайт подписки заблокирован, Лаз скачает её через работающий сервер.")
    Head("Флаги серверов")
    Seg(listOf("emoji" to "Эмодзи", "square" to "Квадратный"), s.flagStyle) { v -> Repo.settings { it.copy(flagStyle = v) } }
    Hint("Эмодзи — как раньше. Квадратный — ровный плоский флаг, сжатый в квадратную плитку без потери деталей.")
    Spacer(Modifier.height(10.dp))
    Seg(listOf("country" to "По стране", "remark" to "Из названия"), s.flagSource) { v -> Repo.settings { it.copy(flagSource = v) } }
    Hint("«По стране» — флаг страны, где вы выходите в интернет (если её удалось узнать). «Из названия» — флаг, который провайдер поставил в имени сервера; если его нет, показывается глобус.")
    Head("Кем представляться")
    Pack(*listOf("laz" to "Лаз", "happ" to "Happ", "hiddify" to "Hiddify", "v2rayng" to "v2rayNG").map { (k, t) -> @Composable { sh: ListItemShapes -> Pick(sh, t, Repo.userAgent(k), s.ua == k) { Repo.settings { it.copy(ua = k) } } } }.toTypedArray())
    Hint("Некоторые панели выдают список серверов только знакомым приложениям. Если серверов нет, Лаз сам попробует другие варианты.")
    Head("Код устройства")
    Pack({ Sw(it, "Отправлять код устройства", "Нужен провайдерам, которые считают устройства", s.hwid) { v -> Repo.settings { x -> x.copy(hwid = v) } } })
    if (s.hwid) TextButton({ clip.setText(AnnotatedString(d.hwid)); Repo.say("Код скопирован") }, modifier = Modifier.tvFocusRing()) { Text(d.hwid, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)) }
}

// ── журнал ──
@Composable private fun LogPage() {
    var all by remember { mutableStateOf<List<LogLine>>(emptyList()) }; var deep by remember { mutableStateOf(false) }; val st = rememberLazyListState(); val clip = LocalClipboardManager.current; val c = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { while (true) { val n = withContext(Dispatchers.IO) { Core.logs(all.lastOrNull()?.s ?: 0) }; if (n.isNotEmpty()) { val end = !st.canScrollForward; all = (all + n).takeLast(500); if (end) st.scrollToItem(all.size) }; delay(700) } }
    DisposableEffect(deep) { if (Core.ready) app.laz.core.Native.logLevel(if (deep) 4 else 2); onDispose { if (Core.ready) app.laz.core.Native.logLevel(2) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { FilterChip(deep, { deep = !deep }, { Text("Подробно") }, modifier = Modifier.tvFocusRing()); Spacer(Modifier.weight(1f)); TextButton({ clip.setText(AnnotatedString(all.joinToString("\n") { "${it.l} ${it.m}" })); Repo.say("Журнал скопирован") }, modifier = Modifier.tvFocusRing()) { Text("Скопировать") } }
        if (all.isEmpty()) Text("Пока тихо: ошибок и предупреждений нет", Modifier.padding(vertical = 24.dp, horizontal = 4.dp), color = c.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), st, contentPadding = PaddingValues(bottom = 24.dp)) { items(all.size, { all[it].s }) { i -> val l = all[i]
            Text(l.m, Modifier.padding(vertical = 3.dp), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = when (l.l) { "error" -> c.error; "warning" -> c.tertiary; else -> c.onSurfaceVariant }) } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun AboutPage() = Body {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography; var turns by remember { mutableIntStateOf(0) }; val r by animateFloatAsState(turns * 120f, spring(.35f, 120f), label = "a")
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(150.dp).clickable(null, null) { turns++ }, Alignment.Center) { listOf(1f to c.primary, .76f to c.primaryContainer, .52f to c.tertiaryContainer, .28f to c.tertiary).forEachIndexed { i, (z, col) -> Box(Modifier.fillMaxSize().scale(z).rotate(r * (1 + i * .5f)).clip(MaterialShapes.Cookie9Sided.toShape()).background(col)) } }
        Spacer(Modifier.height(20.dp)); Text("Лаз", style = ty.displaySmall); Text("Версия ${Repo.VERSION}", style = ty.bodyLarge, color = c.onSurfaceVariant)
    }
    Text("Маленький проход в большой интернет.", Modifier.padding(horizontal = 4.dp), style = ty.titleMedium)
    Text("Внутри ядро Xray ${Core.version} со встроенной Hysteria 2. Лаз не собирает данные: серверы, подписки и настройки хранятся только на телефоне.", Modifier.padding(4.dp), style = ty.bodyMedium, color = c.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Rows(
        Triple(Ico.Refresh, "Проверить обновления", { Repo.scope.launch { Updates.check(manual = true) } }),
        Triple(Ico.AutoAwesome, "Пройти обучение заново", { Repo.settings { it.copy(tourDone = false) } }),
    )
    Head("Открытый код"); Text("Xray-core: MPL 2.0\nJetpack Compose, Material 3, Material Symbols: Apache 2.0\nmaterial-color-utilities: Apache 2.0, MIT\nZXing: Apache 2.0\nRoboto Flex: OFL 1.1\nСписки v2fly и runetfreedom: MIT, GPL 3.0", Modifier.padding(4.dp), style = ty.bodyMedium, color = c.onSurfaceVariant)
}
