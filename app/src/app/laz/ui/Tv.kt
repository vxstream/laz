package app.laz.ui

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val LocalTv = staticCompositionLocalOf { false }

/** Android TV / ТВ-бокс: системный режим TV, Leanback без сенсорного экрана или только режим Leanback. */
fun isTv(ctx: Context): Boolean {
    val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = ctx.packageManager
    return pm.hasSystemFeature("android.software.leanback") && !pm.hasSystemFeature("android.hardware.touchscreen")
}

@Composable fun rememberTv(): Boolean {
    val ctx = LocalContext.current
    val uiMode = LocalConfiguration.current.uiMode
    return remember(ctx, uiMode) { isTv(ctx) }
}

/** Контрастная рамка выбранного пультом элемента. На телефоне — no-op. */
@Composable fun Modifier.tvFocusRing(): Modifier {
    val tv = LocalTv.current
    var focused by remember { mutableStateOf(false) }
    if (!tv) return this
    val primary = MaterialTheme.colorScheme.primary
    val contrast = MaterialTheme.colorScheme.onPrimary
    return this.onFocusChanged { focused = it.isFocused }
        .drawWithContent {
            drawContent()
            if (focused) {
                val stroke = 4.dp.toPx()
                val inset = stroke / 2
                val r = CornerRadius(16.dp.toPx())
                val s = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f))
                drawRoundRect(color = contrast, topLeft = Offset(inset, inset), size = s, cornerRadius = r, style = Stroke(width = stroke))
                drawRoundRect(color = primary, topLeft = Offset(inset, inset), size = s, cornerRadius = r, style = Stroke(width = 1.5.dp.toPx()))
            }
        }
}
