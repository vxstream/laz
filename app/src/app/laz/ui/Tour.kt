package app.laz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

class TourTargets { val map: SnapshotStateMap<String, Rect> = androidx.compose.runtime.mutableStateMapOf() }
val LocalTour = androidx.compose.runtime.staticCompositionLocalOf<TourTargets?> { null }

private data class TourStep(val target: String, val title: String, val text: String)

private val STEPS = listOf(
    TourStep("portal", "Это кнопка подключения", "Нажмите на неё, чтобы включить VPN и обойти блокировки. Пока идёт подключение, фигура перебирает формы, а когда туннель открыт — внутри виден флаг страны, где вы оказались."),
    TourStep("tab1", "Серверы и подписки", "Здесь все ваши серверы: проверяйте пинг, выбирайте самый быстрый и обновляйте подписки. Новая подписка добавляется кнопкой «+»."),
    TourStep("tab2", "Настройки", "Оформление, маршруты, приложения мимо VPN, DNS, вид и источник флагов — всё здесь. Пройти обучение заново можно в «О приложении»."),
)

/** Затемняет всё, кроме подсвеченного элемента, и рассказывает, что это. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun BoxScope.TourOverlay(step: Int, targets: Map<String, Rect>, onNext: () -> Unit, onSkip: () -> Unit) {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography
    val s = STEPS[step.coerceIn(0, STEPS.size - 1)]
    val target = targets[s.target]
    val density = LocalDensity.current
    val appear by animateFloatAsState(1f, tween(260), label = "tour")
    // На TV фокус пульта сразу на «Далее», иначе обучение не пройти без мыши
    val tv = LocalTv.current; val nextFocus = remember { FocusRequester() }
    LaunchedEffect(tv, step) { if (tv) runCatching { nextFocus.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize().zIndex(50f)) {
        val hPx = with(density) { maxHeight.toPx() }
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } }
        }.graphicsLayer { alpha = appear; compositingStrategy = CompositingStrategy.Offscreen }) {
            val hole = target?.takeIf { it.width > 0f && it.height > 0f }?.let { RoundRect(it.inflate(10.dp.toPx()), CornerRadius(30.dp.toPx())) }
            val p = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                if (hole != null) addRoundRect(hole)
            }
            drawPath(p, Color.Black.copy(alpha = .74f))
            if (hole != null) drawRoundRect(c.primary.copy(alpha = .9f), topLeft = Offset(hole.left, hole.top), size = Size(hole.width, hole.height), cornerRadius = CornerRadius(30.dp.toPx()), style = Stroke(2.5.dp.toPx()))
        }
        val card: @Composable () -> Unit = {
            Column(Modifier.padding(horizontal = 20.dp).clip(MaterialTheme.shapes.large).background(c.surfaceContainerHigh).padding(20.dp)) {
                Text("Шаг ${step + 1} из ${STEPS.size}", style = ty.labelMedium, color = c.primary)
                Spacer(Modifier.height(4.dp))
                Text(s.title, style = ty.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(s.text, style = ty.bodyMedium, color = c.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onSkip, Modifier.tvFocusRing()) { Text("Пропустить") }
                    Spacer(Modifier.weight(1f))
                    Button(onNext, ButtonDefaults.shapes(), Modifier.height(48.dp).focusRequester(nextFocus).tvFocusRing()) { Text(if (step >= STEPS.size - 1) "Понятно" else "Далее") }
                }
            }
        }
        if (target == null) {
            Box(Modifier.align(Alignment.Center).padding(horizontal = 20.dp)) { card() }
        } else if (target.center.y < hPx * .5f) {
            Box(Modifier.align(Alignment.TopStart).offset { IntOffset(0, (target.bottom + 22.dp.toPx()).roundToInt()) }.fillMaxWidth()) { card() }
        } else {
            val above = with(density) { (hPx - target.top + 16.dp.toPx()).coerceAtLeast(0f).toDp() }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = above).fillMaxWidth()) { card() }
        }
    }
}
