package app.laz.ui

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

val LocalTv = staticCompositionLocalOf { false }

/** Переопределение режима для UI-тестов; null — определить по конфигурации устройства. */
val LocalTvOverride = staticCompositionLocalOf<Boolean?> { null }

/** Android TV: системный TV-режим или Leanback-устройство без сенсорного экрана. */
fun isTv(ctx: Context, configuration: Configuration = ctx.resources.configuration): Boolean {
    if ((configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = ctx.packageManager
    return pm.hasSystemFeature("android.software.leanback") && !pm.hasSystemFeature("android.hardware.touchscreen")
}

@Composable fun rememberTv(): Boolean {
    val ctx = LocalContext.current
    val configuration = LocalConfiguration.current
    val override = LocalTvOverride.current
    return remember(ctx, configuration.uiMode, override) { override ?: isTv(ctx, configuration) }
}

/** Диалог с явной кнопкой «Назад» вместо bottom sheet: на TV фокус не теряется в жестах. */
@Composable fun TvDialog(
    onDismissRequest: () -> Unit,
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest, modifier = Modifier.focusRequester(closeFocus).tvFocusRing()) { Text("Назад") }
        },
        text = {
            if (scrollContent) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), content = content)
            else Column(Modifier.fillMaxWidth(), content = content)
        },
        modifier = Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.9f),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    )
}

/** Один и тот же контент: bottom sheet на телефоне, focus-диалог на Android TV. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AdaptiveSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(true),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    scrollContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalTv.current) TvDialog(onDismissRequest, scrollContent) { content() }
    else ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState, containerColor = containerColor) { content() }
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
