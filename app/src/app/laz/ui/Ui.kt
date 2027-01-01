package app.laz.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.graphics.shapes.RoundedPolygon
import app.laz.data.*
import app.laz.ui.theme.*
import java.util.Locale

// ── формат ──
private val RU = Locale.forLanguageTag("ru")
private fun num(v: Double) = if (v < 10) String.format(RU, "%.1f", v).removeSuffix(",0") else String.format(RU, "%.0f", v)
fun bytes(b: Long): String { val v = b.toDouble(); return when { b < 1000 -> "$b Б"; v < 1e6 -> num(v / 1024) + " КБ"; v < 1e9 -> num(v / 1048576) + " МБ"; v < 1e12 -> num(v / 1073741824) + " ГБ"; else -> num(v / 1099511627776.0) + " ТБ" } }
fun speed(b: Long) = bytes(b) + "/с"
fun clock(ms: Long): String { val s = ms / 1000; return "%02d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) }
fun days(n: Long) = "$n ${Repo.plural(n.toInt(), "день", "дня", "дней")}"
fun ago(at: Long): String { val m = (System.currentTimeMillis() - at) / 60000; return when { at == 0L -> "ещё не обновлялась"; m < 1 -> "только что"; m < 60 -> "$m мин назад"; m < 1440 -> "${m / 60} ч назад"; else -> days(m / 1440) + " назад" } }

// ── тактильность ──
@Composable fun rememberTap(): (HapticFeedbackType) -> Unit {
    val h = LocalHapticFeedback.current; val on = LocalHaptics.current
    return remember(h, on) { { t: HapticFeedbackType -> if (on) h.performHapticFeedback(t) } }
}
val LocalHaptics = staticCompositionLocalOf { true }

@Composable fun Ic(i: ImageVector, d: String? = null, m: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 24.dp) = Icon(i, d, m.size(size), tint)

/** Иконка в фигуре Material Shapes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Blob(icon: ImageVector, shape: RoundedPolygon, bg: Color, fg: Color, size: Dp = 44.dp, m: Modifier = Modifier) =
    Box(m.size(size).clip(shape.toShape()).background(bg), Alignment.Center) { Ic(icon, tint = fg, size = size * .5f) }

/** Вид флага: emoji — как сейчас, square — ровная квадратная плитка. */
val LocalFlagStyle = staticCompositionLocalOf { "emoji" }
private val GLOBE = "🌍"

/** Флаг страны: в фигуре с эмодзи или квадратной плиткой с настоящим флагом с CDN; если страна неизвестна — глобус. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Flag(iso: String, size: Dp = 44.dp, on: Boolean = false, m: Modifier = Modifier, extras: List<String> = emptyList()) {
    if (LocalFlagStyle.current == "square") SquareFlag(iso, size, on, m, extras) else EmojiFlag(iso, size, on, m, extras)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun EmojiFlag(iso: String, size: Dp, on: Boolean, m: Modifier, extras: List<String>) {
    val shape = remember(iso) { if (iso.isEmpty()) MaterialShapes.Circle else FLAG_SHAPES[(iso[0].code * 7 + iso[1].code) % FLAG_SHAPES.size] }
    val turn by animateFloatAsState(if (on) 90f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "flag")
    val bg = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
    Box(m.size(size), Alignment.Center) {
        Box(Modifier.matchParentSize().rotate(turn).clip(shape.toShape()).background(bg))
        if (iso.isEmpty()) Text(GLOBE, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * .5f).toSp() }, modifier = Modifier.clearAndSetSemantics { contentDescription = "Страна не определена" })
        else Text(Countries.flag(iso), fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * .46f).toSp() }, modifier = Modifier.clearAndSetSemantics { contentDescription = Countries.name(iso) })
        EmojiExtras(extras, size)
    }
}

@Composable private fun SquareFlag(iso: String, size: Dp, on: Boolean, m: Modifier, extras: List<String>) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(size * .3f)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val img = rememberFlagImage(iso)
    Box(m.size(size), Alignment.Center) {
        Box(Modifier.matchParentSize().clip(shape).background(if (on) c.primary else c.surfaceContainerHighest), Alignment.Center) {
            when {
                iso.isEmpty() -> Text(GLOBE, fontSize = with(density) { (size * .56f).toSp() }, modifier = Modifier.clearAndSetSemantics { contentDescription = "Страна не определена" })
                // настоящий флаг вписывается в квадрат без растяжения: пропорции сохраняются, лишние края аккуратно обрезаются
                img != null -> Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> Text(Countries.flag(iso), fontSize = with(density) { (size * .4f).toSp() }, modifier = Modifier.clearAndSetSemantics { contentDescription = Countries.name(iso) })
            }
        }
        if (iso.isNotEmpty()) Box(Modifier.matchParentSize().clip(shape).border(1.dp, c.onSurface.copy(alpha = .16f), shape))
        EmojiExtras(extras, size)
    }
}

/** Контрастная обводка метки: светлая в тёмной теме и тёмная в светлой. */
@Composable
internal fun contrastBadgeColors(): Pair<Color, Color> = if (LocalDark.current) {
    Color(0xFFF7F2EF) to Color(0xFF14100E)
} else {
    Color(0xFF14100E) to Color(0xFFF7F2EF)
}

/** Эмодзи без плитки: широкая обводка снизу и обычная заливка поверх неё. */
@Composable private fun StrokedEmoji(e: String, fs: TextUnit, outline: Color, foreground: Color, strokeWidth: Float) {
    val style = TextStyle.Default.copy(
        fontSize = fs,
        color = outline,
        drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round),
    )
    val fill = TextStyle.Default.copy(fontSize = fs, color = foreground, drawStyle = Fill)
    Box(Modifier, Alignment.Center) {
        Text(e, style = style, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
        Text(e, style = fill, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** До четырёх эмодзи из названия сервера — отдельные значки у углов флага.
 *  Никакой квадратной подложки: видна только обводка по форме значка. */
@Composable private fun BoxScope.EmojiExtras(extras: List<String>, size: Dp) {
    if (extras.isEmpty()) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val (outline, foreground) = contrastBadgeColors()
    val badgeSize = size * .46f
    val fs = with(density) { (size * .30f).toSp() }
    val strokeWidth = with(density) { 1.5.dp.toPx() }
    val out = size * .18f
    Box(Modifier.matchParentSize()) {
        extras.take(4).forEachIndexed { i, e ->
            val al = when (i) { 0 -> Alignment.BottomEnd; 1 -> Alignment.TopEnd; 2 -> Alignment.BottomStart; else -> Alignment.TopStart }
            val dx = if (i == 0 || i == 1) out else -out
            val dy = if (i == 0 || i == 2) out else -out
            Box(
                Modifier.align(al).offset(dx, dy).size(badgeSize)
                    .clearAndSetSemantics { contentDescription = "Эмодзи $e" },
                Alignment.Center,
            ) {
                StrokedEmoji(e, fs, outline, foreground, strokeWidth)
            }
        }
    }
}
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val FLAG_SHAPES by lazy { with(MaterialShapes) { listOf(Cookie7Sided, Cookie9Sided, Cookie6Sided, Clover8Leaf, Sunny, Cookie4Sided, Pentagon, Cookie12Sided) } }

/** Значок пинга: число, волна при проверке, прочерк для мёртвых. Нажатие проверяет только этот сервер. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun PingBadge(p: Ping, full: Boolean, onClick: () -> Unit, m: Modifier = Modifier) {
    val ms = if (full) p.full else p.rtt
    val (bg, fg) = when (p.state) { Ping.OK -> quality(ms); Ping.DEAD -> quality(0); else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant }
    val b by animateColorAsState(bg, label = "b"); val f by animateColorAsState(fg, label = "f")
    val r by animateDpAsState(if (p.state == Ping.TEST) 18.dp else 12.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "r")
    Box(
        m.clip(RoundedCornerShape(r)).background(b).clickable(onClickLabel = "Проверить", onClick = onClick).tvFocusRing().heightIn(min = 36.dp).widthIn(min = 52.dp).padding(horizontal = 10.dp)
            .semantics { contentDescription = when (p.state) { Ping.OK -> "Пинг $ms мс"; Ping.DEAD -> "Не отвечает"; Ping.TEST -> "Проверяется"; else -> "Проверить пинг" } },
        Alignment.Center,
    ) {
        AnimatedContent(p.state to ms, transitionSpec = { (slideInVertically { it / 2 } + fadeIn() + scaleIn(initialScale = .7f)) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) using SizeTransform(false) }, contentAlignment = Alignment.Center, label = "ping") { (s, v) ->
            when (s) {
                Ping.TEST -> LoadingIndicator(Modifier.size(28.dp), color = f)
                Ping.OK -> Text("$v", color = f, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Ping.DEAD -> Ic(Ico.Close, tint = f, size = 18.dp)
                else -> Ic(Ico.Speed, tint = f, size = 20.dp)
            }
        }
    }
}

/** Цифры, которые прокатываются по одной. */
@Composable fun Rolling(text: String, style: TextStyle, color: Color = Color.Unspecified, m: Modifier = Modifier) = Row(m.clearAndSetSemantics { contentDescription = text }) {
    val calm = LocalCalm.current
    text.forEachIndexed { i, c ->
        if (calm || !c.isDigit()) Text("$c", style = style, color = color)
        else key(text.length - i) { AnimatedContent(c, transitionSpec = { (slideInVertically(spring(.7f, 500f)) { it } + fadeIn(tween(120))) togetherWith (slideOutVertically(spring(.9f, 500f)) { -it } + fadeOut(tween(120))) using SizeTransform(false) }, label = "d") { Text("$it", style = style, color = color) } }
    }
}

/** Заголовок, буквы которого приходят по одной с пружиной. */
@Composable fun Letters(text: String, style: TextStyle, color: Color, m: Modifier = Modifier) {
    val calm = LocalCalm.current
    // одни часы на всё слово; пружина каждой буквы считается формулой
    val t = remember(text) { Animatable(0f) }; val end = .9f + text.length * .024f
    LaunchedEffect(text) { if (calm) t.snapTo(end) else t.animateTo(end, tween((end * 1000).toInt(), easing = LinearEasing)) }
    Row(m.clearAndSetSemantics { contentDescription = text }, Arrangement.Center) {
        text.forEachIndexed { i, c ->
            Text("$c", style = style, color = color, modifier = Modifier.graphicsLayer {
                val x = (t.value - i * .024f).coerceAtLeast(0f); val v = if (t.value >= end) 1f else 1f - kotlin.math.exp(-8.5f * x) * kotlin.math.cos(17f * x)
                translationY = (1 - v) * 26.dp.toPx(); alpha = (x * 9f).coerceIn(0f, 1f); scaleY = .6f + .4f * v; scaleX = .8f + .2f * v
            })
        }
    }
}

@Composable fun OneLine(text: String, style: TextStyle, color: Color, m: Modifier = Modifier, min: TextUnit = 14.sp) =
    BasicText(text, m, style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(min, style.fontSize, 1.sp))

/** Подсказка-баннер. */
@Composable fun Note(text: String, bg: Color, fg: Color, icon: ImageVector? = null, m: Modifier = Modifier, action: String = "", onAction: () -> Unit = {}) =
    Row(m.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(bg).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, tint = fg, size = 20.dp); Spacer(Modifier.width(12.dp)) }
        Text(text, Modifier.weight(1f).padding(vertical = 4.dp), color = fg, style = MaterialTheme.typography.bodyMedium)
        if (action.isNotEmpty()) TextButton(onAction, modifier = Modifier.tvFocusRing(), colors = ButtonDefaults.textButtonColors(contentColor = fg)) { Text(action) }
    }

@Composable fun Dot(c: Color, s: Dp = 8.dp) = Box(Modifier.size(s).clip(CircleShape).background(c))

fun Server.kind(): String = when (proto) {
    "json" -> transport.ifEmpty { "конфиг" }.replaceFirstChar { it.uppercase() }
    "hysteria2" -> "Hysteria 2" + when (security) { "obfs" -> " · obfs"; else -> "" }
    "shadowsocks" -> "Shadowsocks"
    "wireguard" -> "WireGuard"
    else -> proto.replaceFirstChar { it.uppercase() }.let { if (it == "Vless") "VLESS" else if (it == "Vmess") "VMess" else it } +
        (if (transport !in listOf("", "tcp")) " · " + when (transport) { "ws" -> "WS"; "grpc" -> "gRPC"; "xhttp" -> "XHTTP"; "kcp" -> "mKCP"; "httpupgrade" -> "HTTPUpgrade"; else -> transport } else "") +
        when (security) { "reality" -> " · Reality"; "tls" -> " · TLS"; "enc" -> " · шифрование VLESS"; else -> "" }
}
val Server.open get() = proto in listOf("vless", "trojan", "socks", "http") && security in listOf("none", "")
/** Флаг сервера: по определённой стране выхода (country) или из названия/ремарки (remark). */
fun iso(s: Server, p: Ping?, source: String = "country") = if (source == "remark") s.country else p?.loc?.takeIf { it.length == 2 } ?: s.country
