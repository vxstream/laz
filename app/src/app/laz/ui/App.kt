package app.laz.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.laz.data.*
import app.laz.ui.settings.*
import app.laz.ui.theme.*
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.hypot

/** Действия, которым нужна Activity. */
class Actions(val toggle: () -> Unit, val paste: () -> Unit, val scan: () -> Unit, val manual: () -> Unit, val apps: () -> Unit, private val pick: (Server, Boolean) -> Unit) {
    fun choose(s: Server, connect: Boolean = false) = pick(s, connect)
}

/** Смена темы: новая проступает сквозь растущий «лаз» из точки касания. */
val LocalReveal = staticCompositionLocalOf<(Offset, () -> Unit) -> Unit> { { _, f -> f() } }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun App(toggle: () -> Unit, paste: () -> Unit, scan: () -> Unit, choose: (Server, Boolean) -> Unit, startTab: Int = 0, startPage: Page? = null) {
    val d by Repo.data.collectAsState()
    val layer = rememberGraphicsLayer(); val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf<ImageBitmap?>(null) }; var from by remember { mutableStateOf(Offset.Zero) }; val hole = remember { Animatable(0f) }
    val calm = d.settings.calm
    val tour = remember { TourTargets() }
    var tourStep by remember { mutableIntStateOf(if (d.settings.tourDone) -1 else 0) }
    LaunchedEffect(d.settings.tourDone) { tourStep = if (d.settings.tourDone) -1 else 0 }
    val upd by Updates.state.collectAsState()
    val reveal: (Offset, () -> Unit) -> Unit = remember(calm) { { at, f ->
        if (calm) f() else scope.launch {
            old = runCatching { layer.toImageBitmap() }.getOrNull(); from = at; hole.snapTo(0f); f()
            if (old != null) { withFrameNanos { }; hole.animateTo(1f, tween(720, easing = CubicBezierEasing(.3f, 0f, .1f, 1f))); old = null }
        }
        Unit
    } }
    val shape = remember { androidx.graphics.shapes.Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie9Sided).toPath(0f) }
    LazTheme(d.settings) { CompositionLocalProvider(LocalReveal provides reveal, LocalHaptics provides d.settings.haptics, LocalFlagStyle provides d.settings.flagStyle, LocalTour provides tour, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.fillMaxSize().drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
            old?.let { img ->
                val far = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height)).maxOf { hypot(it.x - from.x, it.y - from.y) }
                val k = hole.value * far * 2.5f; val b = shape.getBounds()
                val p = Path().apply { addPath(shape); transform(Matrix().apply { translate(from.x, from.y); rotateZ(hole.value * 70f); scale(k, k); translate(-b.center.x, -b.center.y) }) }
                clipPath(p, ClipOp.Difference) { drawImage(img) }
            }
        }) {
            Shell(d, toggle, paste, scan, choose, startTab, startPage, tour)
            if (tourStep >= 0) TourOverlay(tourStep, tour.map,
                onNext = { if (tourStep >= 2) { Repo.settings { it.copy(tourDone = true) }; tourStep = -1 } else tourStep++ },
                onSkip = { Repo.settings { it.copy(tourDone = true) }; tourStep = -1 })
        }
        if (upd !is UpdateState.Idle) UpdateSheet(upd)
    } }
}

private class Tab(val title: String, val icon: ImageVector, val fill: ImageVector)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun Shell(d: AppData, toggle: () -> Unit, paste: () -> Unit, scan: () -> Unit, choose: (Server, Boolean) -> Unit, startTab: Int, startPage: Page?, tour: TourTargets) {
    val pings by Repo.pings.collectAsState(); val pager = rememberPagerState(startTab) { 3 }; val sc = rememberCoroutineScope(); val tap = rememberTap(); val c = MaterialTheme.colorScheme
    var page by remember { mutableStateOf(startPage) }; var manual by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Repo.toast.collect { m -> snack.currentSnackbarData?.dismiss(); sc.launch { snack.showSnackbar(m) } } }
    val act = remember { Actions(toggle, paste, scan, { manual = true }, { page = Page.Apps; sc.launch { pager.scrollToPage(2) } }, choose) }
    val tabs = remember { listOf(Tab("Главная", Ico.Home, Ico.HomeFill), Tab("Серверы", Ico.Dns, Ico.DnsFill), Tab("Настройки", Ico.Settings, Ico.SettingsFill)) }
    fun go(i: Int) { page = null; sc.launch { pager.animateScrollToPage(i, animationSpec = spring(.82f, 320f)) } }

    val tv = LocalTv.current
    val navFocus = remember { FocusRequester() }
    LaunchedEffect(tv) { if (tv) runCatching { navFocus.requestFocus() } }
    // На TV вкладки переключаются через левую рейку (фокус пульта). Глобальный перехват Left/Right убран:
    // он ломал слайдеры, поля ввода и списки, где Left/Right нужны для навигации внутри экрана.
    BoxWithConstraints(Modifier.fillMaxSize().background(c.surface)) {
        val rail = maxWidth > 640.dp || tv
        // запас под overscan телевизора, чтобы крайние элементы не обрезались
        Row(Modifier.fillMaxSize().then(if (tv) Modifier.padding(start = 28.dp, top = 16.dp, end = 28.dp, bottom = 16.dp) else Modifier)) {
            if (rail) WideNavigationRail(Modifier.fillMaxHeight()) { tabs.forEachIndexed { i, t -> WideNavigationRailItem(pager.targetPage == i, { tap(HapticFeedbackType.ContextClick); go(i) }, { NavIcon(t, pager.targetPage == i) }, { Text(t.title) }, railExpanded = false, modifier = (if (i == 0) Modifier.focusRequester(navFocus) else Modifier).onGloballyPositioned { tour.map["tab$i"] = it.boundsInRoot() }.tvFocusRing()) } }
            Column(Modifier.weight(1f)) {
                Box(Modifier.weight(1f)) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, userScrollEnabled = !tv && page == null) { i ->
                        Box(Modifier.fillMaxSize().graphicsLayer { val o = ((pager.currentPage - i) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f); alpha = 1 - o * .5f; scaleX = 1 - o * .06f; scaleY = scaleX }.statusBarsPadding()) {
                            when (i) { 0 -> Home(d, pings, act); 1 -> Servers(d, pings, act); else -> SettingsStack(d, page) { page = it } }
                        }
                    }
                    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { Snackbar(it, shape = RoundedCornerShape(20.dp), containerColor = c.inverseSurface, contentColor = c.inverseOnSurface) }
                }
                if (!rail) ShortNavigationBar(containerColor = c.surfaceContainer) { tabs.forEachIndexed { i, t -> val on = pager.targetPage == i
                    ShortNavigationBarItem(on, { tap(HapticFeedbackType.ContextClick); go(i) }, { NavIcon(t, on) }, { Text(t.title) }, modifier = Modifier.onGloballyPositioned { tour.map["tab$i"] = it.boundsInRoot() }) } }
            }
        }
    }
    PredictiveTab(page == null && pager.currentPage != 0) { go(0) }
    if (manual) ManualSheet({ manual = false }, scan)
}

@Composable private fun PredictiveTab(on: Boolean, f: () -> Unit) = androidx.activity.compose.BackHandler(on, f)

@Composable private fun NavIcon(t: Tab, on: Boolean) {
    val z = remember { Animatable(1f) }; val calm = LocalCalm.current
    LaunchedEffect(on) { if (on && !calm) { z.snapTo(.7f); z.animateTo(1f, spring(.32f, 420f)) } }
    Box(Modifier.graphicsLayer { scaleX = z.value; scaleY = z.value }) { Crossfade(on, label = "nav") { Ic(if (it) t.fill else t.icon) } }
}

/** Страницы настроек с предсказывающим жестом «назад»: экран поджимается вслед за пальцем. */
@Composable private fun SettingsStack(d: AppData, page: Page?, set: (Page?) -> Unit) {
    val drag = remember { Animatable(0f) }; val sc = rememberCoroutineScope()
    PredictiveBackHandler(page != null) { ev -> try { ev.collect { drag.snapTo(it.progress) }; set(null); sc.launch { drag.animateTo(0f, tween(250)) } } catch (e: kotlinx.coroutines.CancellationException) { sc.launch { drag.animateTo(0f, spring()) }; throw e } }
    AnimatedContent(page, transitionSpec = {
        if (targetState != null) (slideInHorizontally(spring(.8f, 380f)) { it / 3 } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(spring(.9f, 380f)) { -it / 5 } + fadeOut(tween(120)))
        else (slideInHorizontally(spring(.85f, 380f)) { -it / 5 } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(spring(.9f, 380f)) { it / 3 } + fadeOut(tween(120)))
    }, label = "page") { p ->
        if (p == null) SettingsRoot(d) { set(it) }
        else Box(Modifier.fillMaxSize().graphicsLayer { val k = drag.value; scaleX = 1 - k * .09f; scaleY = scaleX; translationX = k * 26.dp.toPx(); shape = RoundedCornerShape(32.dp * k); clip = k > 0f }.background(MaterialTheme.colorScheme.surface)) { PageHost(p, d) { set(null) } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun ManualSheet(close: () -> Unit, scan: () -> Unit) {
    var t by remember { mutableStateOf("") }; val c = MaterialTheme.colorScheme; val tv = LocalTv.current
    val r = remember(t) { if (t.isBlank()) null else Sub.classify(t) }
    Sheet(close) {
        Text("Добавить", style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(12.dp))
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8, shape = MaterialTheme.shapes.medium, placeholder = { Text("Ссылка на подписку или серверы, по одному в строке") })
        AnimatedContent(when (r) { null -> ""; is Sub.Import.Url -> "Подписка ${r.name}"; is Sub.Import.Servers -> if (r.list.size == 1) "${r.list[0].kind()}: ${Countries.stripFlag(r.list[0].name)}" else "${r.list.size} ${Repo.plural(r.list.size, "сервер", "сервера", "серверов")}" + if (r.skipped > 0) ", не поддерживается: ${r.skipped}" else ""; is Sub.Import.Routing -> "Маршруты «${r.routing.Name}»"; is Sub.Import.Bad -> r.why }, Modifier.padding(horizontal = 4.dp, vertical = 10.dp), label = "rec") { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (r is Sub.Import.Bad) c.error else c.primary, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ if (Repo.import(t)) close() }, ButtonDefaults.shapes(), Modifier.weight(1f).tvFocusRing().height(56.dp), enabled = r != null && r !is Sub.Import.Bad) { Text("Добавить") }
            // На TV камеры нет — кнопка QR скрыта, остаётся ввод с клавиатуры
            if (!tv) FilledTonalIconButton({ close(); scan() }, IconButtonDefaults.shapes(), Modifier.size(56.dp)) { Ic(Ico.QrCodeScanner, "Сканировать QR-код") }
        }
    }
}
