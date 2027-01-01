package app.laz.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import app.laz.data.Countries
import app.laz.ui.theme.LocalCalm
import app.laz.vpn.Phase
import kotlinx.coroutines.launch
import kotlin.math.*

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val PORTALS: List<Triple<String, String, RoundedPolygon>> by lazy { with(MaterialShapes) { listOf(
    Triple("cookie", "Печенье", Cookie9Sided), Triple("sunny", "Солнце", Sunny), Triple("clover", "Клевер", Clover8Leaf), Triple("flower", "Цветок", Flower), Triple("burst", "Вспышка", SoftBurst),
    Triple("puffy", "Облако", Puffy), Triple("gem", "Камень", Gem), Triple("heart", "Сердце", Heart), Triple("pixel", "Пиксель", PixelCircle), Triple("circle", "Круг", Circle),
) } }
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val SEARCH by lazy { with(MaterialShapes) { listOf(SoftBurst, Cookie9Sided, Pentagon, Pill, Sunny, Cookie4Sided, Oval, Flower) } }
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val LUCKY by lazy { with(MaterialShapes) { listOf(Cookie12Sided, Sunny, Clover8Leaf, Flower, SoftBurst, Cookie7Sided) } }

/**
 * Лаз. Закрыт — цельная фигура. Подключение — фигура перебирает формы. Открыт — внутри раскручивается
 * уходящий вглубь тоннель, а в его конце виден флаг страны, где вы «вылезли». Скорость тоннеля — от трафика.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Portal(phase: Phase, since: Long, load: Float, style: String, iso: String, onClick: () -> Unit, m: Modifier = Modifier) {
    val calm = LocalCalm.current; val c = MaterialTheme.colorScheme
    val busy = phase == Phase.Connecting || phase == Phase.Reconnecting; val on = phase == Phase.On
    val own = PORTALS.firstOrNull { it.first == style }?.third

    // форма
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(busy) { while (busy) { kotlinx.coroutines.delay(620); step++ } }
    val target = when { busy -> SEARCH[step % SEARCH.size]; own != null -> own; on -> LUCKY[((since / 1000) % LUCKY.size).toInt()]; else -> MaterialShapes.Cookie9Sided }
    var from by remember { mutableStateOf(target) }; var to by remember { mutableStateOf(target) }
    val prog = remember { Animatable(1f) }
    LaunchedEffect(target) { if (to !== target) { from = to; to = target; prog.snapTo(0f); prog.animateTo(1f, spring(if (busy) .62f else .5f, 200f)) } }
    val morph = remember(from, to) { Morph(from, to) }

    val open by animateFloatAsState(if (on) 1f else if (busy) .34f else 0f, spring(.55f, if (on) 90f else 160f), label = "open")
    val edge by animateColorAsState(if (phase == Phase.Failed) c.errorContainer else if (on || busy) c.primary else c.primaryContainer, tween(500), label = "edge")
    val deep by animateColorAsState(if (on) c.primaryContainer else lerp(c.primary, c.primaryContainer, .5f), tween(700), label = "deep")
    val far by animateColorAsState(if (on) c.tertiaryContainer else c.primaryContainer, tween(900), label = "far")

    // время: один счётчик на поворот, один на полёт
    val spin = remember { mutableFloatStateOf(0f) }; val fly = remember { mutableFloatStateOf(0f) }
    val vSpin by animateFloatAsState(if (busy) 70f else if (on) 9f else 3.5f, tween(900), label = "vs")
    val vFly by animateFloatAsState(if (on) .22f + load * 1.5f else if (busy) .8f else .1f, tween(1200), label = "vf")
    if (!calm) LaunchedEffect(Unit) {
        var last = 0L
        while (true) withInfiniteAnimationFrameNanos { t -> if (last != 0L) { val dt = ((t - last) / 1e9f).coerceAtMost(.05f); spin.floatValue = (spin.floatValue + dt * vSpin) % 3600f; fly.floatValue += dt * vFly }; last = t }
    }

    // ударная волна при открытии, дрожь при ошибке
    val wave = remember { Animatable(1f) }; val shake = remember { Animatable(0f) }
    val was = remember { mutableStateOf(phase) }
    LaunchedEffect(phase) {
        if (phase == Phase.On && was.value != Phase.On && !calm) launch { wave.snapTo(0f); wave.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
        if (phase == Phase.Failed && was.value != Phase.Failed) launch { shake.animateTo(0f, spring(.18f, 900f), initialVelocity = 2600f) }
        was.value = phase
    }
    val src = remember { MutableInteractionSource() }; val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) .9f else 1f, spring(.42f, 420f), label = "press")

    Box(
        m.aspectRatio(1f).graphicsLayer { translationX = shake.value; scaleX = press; scaleY = press }
            .clickable(src, null, onClick = onClick)
            .tvFocusRing()
            .semantics { role = Role.Button; contentDescription = if (on || busy) "Отключить VPN" else "Включить VPN" },
        Alignment.Center,
    ) {
        val path = remember { Path() }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * .84f
            morph.toPath(prog.value, path)
            val b = path.getBounds(); val cx = b.center.x; val cy = b.center.y
            fun shape(s: Float, rot: Float, col: Color, style: DrawStyle = Fill) {
                if (s <= .004f || col.alpha <= 0f) return
                withTransform({ translate(center.x, center.y); rotate(rot, Offset.Zero); scale(r * s, r * s, Offset.Zero); translate(-cx, -cy) }) { drawPath(path, col, style = style) }
            }
            if (wave.value < 1f) for (k in 0..1) { val w = (wave.value - k * .16f).coerceIn(0f, 1f); if (w > 0f) shape(1f + w * .5f, spin.floatValue + w * 40f, c.primary.copy(alpha = (1 - w) * .5f), Stroke((1 - w) * .06f)) }
            shape(1f, spin.floatValue, edge)
            val n = 6
            if (open > .001f) for (i in n - 1 downTo 0) {
                val t = (i + (fly.floatValue % 1f)) / n               // 0 — глубина, 1 — у входа
                val s = t.pow(1.25f)
                val col = if (t > .5f) lerp(deep, edge, (t - .5f) * 2) else lerp(far, deep, t * 2)
                shape(s * open.coerceAtMost(1.04f), spin.floatValue + (1 - t) * 75f * open, col)
            }
            // искры трафика летят на вас
            if (on && load > .02f && !calm) {
                val cnt = (6 + load * 26).toInt()
                for (i in 0 until cnt) {
                    val h = (i * .618034f) % 1f; val p = (h + fly.floatValue * (.55f + h * .5f)) % 1f; val a = i * 2.399963f + p * .9f
                    val d = r * .5f * p.pow(1.4f) * .9f
                    drawCircle(c.onPrimaryContainer.copy(alpha = (sin(p * PI).toFloat()) * .55f), (1.2f + p * 3.6f).dp.toPx(), Offset(center.x + cos(a) * d, center.y + sin(a) * d))
                }
            }
        }
        // конец тоннеля
        AnimatedContent(if (on && iso.isNotEmpty()) iso else if (busy) "…" else if (on) "on" else "off", transitionSpec = { (scaleIn(spring(.45f, 260f), .2f) + fadeIn()) togetherWith (scaleOut(targetScale = 1.6f) + fadeOut(tween(160))) }, contentAlignment = Alignment.Center, label = "core") { k ->
            when (k) {
                "off" -> Ic(Ico.PowerSettingsNew, tint = if (phase == Phase.Failed) c.onErrorContainer else c.onPrimaryContainer, size = 76.dp)
                "…" -> Spacer(Modifier.size(64.dp))
                "on" -> Ic(Ico.Check, tint = c.onTertiaryContainer, size = 56.dp)
                else -> {
                    val square = LocalFlagStyle.current == "square"
                    val img = rememberFlagImage(if (square) k else "")
                    if (square && img != null) Image(img, null, Modifier.size(104.dp).clip(RoundedCornerShape(26.dp)), contentScale = ContentScale.Crop)
                    else if (square) Spacer(Modifier.size(104.dp))
                    else Text(Countries.flag(k), fontSize = 54.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** График скорости за минуту: ползёт непрерывно, без рывков раз в секунду. */
@Composable fun Graph(down: List<Float>, up: List<Float>, m: Modifier = Modifier) {
    val calm = LocalCalm.current
    val a = MaterialTheme.colorScheme.primary; val b = MaterialTheme.colorScheme.tertiary
    val shift = remember { Animatable(0f) }
    LaunchedEffect(down) { if (!calm) { shift.snapTo(1f); shift.animateTo(0f, tween(1000, easing = LinearEasing)) } }
    val peak = max(down.max(), up.max()).coerceAtLeast(24_000f)
    val top by animateFloatAsState(peak, spring(1f, 60f), label = "peak")
    val p = remember { Path() }
    Canvas(m) {
        val step = size.width / (down.size - 2)
        fun line(v: List<Float>, col: Color, fill: Boolean) {
            p.rewind()
            fun x(i: Int) = (i - 1 + shift.value) * step
            fun y(i: Int) = size.height - 3.dp.toPx() - (v[i] / top).coerceIn(0f, 1f) * (size.height - 8.dp.toPx())
            p.moveTo(x(0), y(0))
            for (i in 1 until v.size) { val mx = (x(i - 1) + x(i)) / 2; p.cubicTo(mx, y(i - 1), mx, y(i), x(i), y(i)) }
            drawPath(p, col, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            if (fill) { p.lineTo(x(v.size - 1), size.height); p.lineTo(x(0), size.height); p.close(); drawPath(p, Brush.verticalGradient(listOf(col.copy(alpha = .28f), Color.Transparent))) }
        }
        clipRect { line(up, b, false); line(down, a, true) }
    }
}
