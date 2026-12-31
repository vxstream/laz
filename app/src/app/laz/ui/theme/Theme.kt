package app.laz.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.laz.R
import app.laz.data.Settings
import app.laz.ui.LocalTv
import app.laz.ui.rememberTv
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.dynamiccolor.DynamicScheme.Platform
import com.materialkolor.dynamiccolor.Variant
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.*

class Look(val id: String, val title: String, val seed: Long, val v: Variant)

/** «Система» (Material You) и «Свой цвет» добавляются в списке отдельно. */
val THEMES = listOf(
    Look("laz", "Лаз", 0xFFFF6B35, Variant.VIBRANT),
    Look("peach", "Персик", 0xFFFF9E80, Variant.EXPRESSIVE),
    Look("cherry", "Вишня", 0xFFC2185B, Variant.VIBRANT),
    Look("melon", "Арбуз", 0xFFE53950, Variant.FRUIT_SALAD),
    Look("grass", "Трава", 0xFF5BB318, Variant.VIBRANT),
    Look("lime", "Лайм", 0xFFC6E000, Variant.EXPRESSIVE),
    Look("mint", "Мята", 0xFF1DBF9B, Variant.TONAL_SPOT),
    Look("moss", "Мох", 0xFF6B7F3A, Variant.CONTENT),
    Look("sea", "Море", 0xFF00A3C7, Variant.VIBRANT),
    Look("ice", "Лёд", 0xFF7FB6E8, Variant.NEUTRAL),
    Look("sky", "Небо", 0xFF3D7DFF, Variant.VIBRANT),
    Look("bilberry", "Черника", 0xFF4B4FD6, Variant.FIDELITY),
    Look("lilac", "Сирень", 0xFF9C6ADE, Variant.EXPRESSIVE),
    Look("lavender", "Лаванда", 0xFF9A8FE0, Variant.TONAL_SPOT),
    Look("neon", "Неон", 0xFFFF00C8, Variant.RAINBOW),
    Look("aurora", "Сияние", 0xFF00E6A8, Variant.FRUIT_SALAD),
    Look("sunset", "Закат", 0xFFFF7A00, Variant.FRUIT_SALAD),
    Look("honey", "Мёд", 0xFFE0A100, Variant.VIBRANT),
    Look("sand", "Песок", 0xFFB59B73, Variant.TONAL_SPOT),
    Look("coffee", "Кофе", 0xFF7B4B32, Variant.CONTENT),
    Look("smoke", "Дым", 0xFF7C8894, Variant.NEUTRAL),
    Look("graphite", "Графит", 0xFF444444, Variant.MONOCHROME),
)

val STYLES = listOf("auto" to "Как задумано", "TONAL_SPOT" to "Спокойный", "VIBRANT" to "Сочный", "EXPRESSIVE" to "Экспрессивный", "FRUIT_SALAD" to "Фруктовый", "RAINBOW" to "Радужный", "FIDELITY" to "Точный", "NEUTRAL" to "Приглушённый", "MONOCHROME" to "Без цвета")

fun scheme(seed: Int, v: Variant, dark: Boolean, contrast: Double): ColorScheme {
    val h = Hct.fromInt(seed); val s25 = SpecVersion.SPEC_2025; val s21 = SpecVersion.SPEC_2021; val p = Platform.PHONE
    val d: DynamicScheme = when (v) {
        Variant.MONOCHROME -> SchemeMonochrome(h, dark, contrast, s21, p)
        Variant.NEUTRAL -> SchemeNeutral(h, dark, contrast, s25, p)
        Variant.VIBRANT -> SchemeVibrant(h, dark, contrast, s25, p)
        Variant.EXPRESSIVE -> SchemeExpressive(h, dark, contrast, s25, p)
        Variant.FIDELITY -> SchemeFidelity(h, dark, contrast, s21, p)
        Variant.CONTENT -> SchemeContent(h, dark, contrast, s21, p)
        Variant.RAINBOW -> SchemeRainbow(h, dark, contrast, s21, p)
        Variant.FRUIT_SALAD -> SchemeFruitSalad(h, dark, contrast, s21, p)
        else -> SchemeTonalSpot(h, dark, contrast, s25, p)
    }
    fun c(i: Int) = Color(i)
    return ColorScheme(
        primary = c(d.primary), onPrimary = c(d.onPrimary), primaryContainer = c(d.primaryContainer), onPrimaryContainer = c(d.onPrimaryContainer), inversePrimary = c(d.inversePrimary),
        secondary = c(d.secondary), onSecondary = c(d.onSecondary), secondaryContainer = c(d.secondaryContainer), onSecondaryContainer = c(d.onSecondaryContainer),
        tertiary = c(d.tertiary), onTertiary = c(d.onTertiary), tertiaryContainer = c(d.tertiaryContainer), onTertiaryContainer = c(d.onTertiaryContainer),
        background = c(d.background), onBackground = c(d.onBackground), surface = c(d.surface), onSurface = c(d.onSurface), surfaceVariant = c(d.surfaceVariant), onSurfaceVariant = c(d.onSurfaceVariant), surfaceTint = c(d.surfaceTint),
        inverseSurface = c(d.inverseSurface), inverseOnSurface = c(d.inverseOnSurface), error = c(d.error), onError = c(d.onError), errorContainer = c(d.errorContainer), onErrorContainer = c(d.onErrorContainer),
        outline = c(d.outline), outlineVariant = c(d.outlineVariant), scrim = c(d.scrim), surfaceBright = c(d.surfaceBright), surfaceDim = c(d.surfaceDim),
        surfaceContainer = c(d.surfaceContainer), surfaceContainerHigh = c(d.surfaceContainerHigh), surfaceContainerHighest = c(d.surfaceContainerHighest), surfaceContainerLow = c(d.surfaceContainerLow), surfaceContainerLowest = c(d.surfaceContainerLowest),
        primaryFixed = c(d.primaryFixed), primaryFixedDim = c(d.primaryFixedDim), onPrimaryFixed = c(d.onPrimaryFixed), onPrimaryFixedVariant = c(d.onPrimaryFixedVariant),
        secondaryFixed = c(d.secondaryFixed), secondaryFixedDim = c(d.secondaryFixedDim), onSecondaryFixed = c(d.onSecondaryFixed), onSecondaryFixedVariant = c(d.onSecondaryFixedVariant),
        tertiaryFixed = c(d.tertiaryFixed), tertiaryFixedDim = c(d.tertiaryFixedDim), onTertiaryFixed = c(d.onTertiaryFixed), onTertiaryFixedVariant = c(d.onTertiaryFixedVariant),
    )
}

private fun ColorScheme.amoled(): ColorScheme { fun k(c: Color, f: Float) = lerp(c, Color.Black, f)
    return copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = k(surfaceContainerLow, .45f), surfaceContainer = k(surfaceContainer, .4f), surfaceContainerHigh = k(surfaceContainerHigh, .3f), surfaceContainerHighest = k(surfaceContainerHighest, .2f)) }

val canDynamic get() = Build.VERSION.SDK_INT >= 31
fun hueSeed(h: Float) = Hct.from(h.toDouble(), 90.0, 58.0).toInt()

@Composable fun isDark(s: Settings) = when (s.dark) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

@Composable fun rememberScheme(s: Settings, dark: Boolean = isDark(s)): ColorScheme {
    val ctx = LocalContext.current
    return remember(s.theme, s.customHue, s.style, s.contrast, s.amoled, dark) {
        val th = THEMES.firstOrNull { it.id == s.theme }
        val v = if (s.style == "auto") th?.v ?: Variant.VIBRANT else runCatching { Variant.valueOf(s.style) }.getOrDefault(Variant.VIBRANT)
        val base = when {
            s.theme == "system" && canDynamic && s.style == "auto" && s.contrast == 0f -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            s.theme == "system" && canDynamic -> scheme(ctx.getColor(android.R.color.system_accent1_500), v, dark, s.contrast.toDouble())
            s.theme == "custom" -> scheme(hueSeed(s.customHue), v, dark, s.contrast.toDouble())
            else -> scheme((th ?: THEMES[0]).seed.toInt(), v, dark, s.contrast.toDouble())
        }
        if (s.amoled && dark) base.amoled() else base
    }
}

// ── Roboto Flex: одна вариативная гарнитура, характер задают ширина и вес ──
fun flex(w: Int, width: Float = 100f, opsz: Float = 14f) = FontFamily(Font(R.font.laz, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width), FontVariation.Setting("opsz", opsz))))
val Wide = flex(820, 138f, 48f)
val WideSoft = flex(660, 118f, 28f)
private val T600 = flex(620, 104f, 18f)
private val T500 = flex(520, 102f)
private val T400 = flex(410)
val Digits = flex(700, 112f, 36f)

private fun st(f: FontFamily, w: Int, s: Int, l: Int, t: Float = 0f) = TextStyle(fontFamily = f, fontWeight = FontWeight(w), fontSize = s.sp, lineHeight = l.sp, letterSpacing = t.em)
val LazType = Typography(
    displayLarge = st(Wide, 820, 52, 56, -.02f), displayMedium = st(Wide, 820, 42, 46, -.02f), displaySmall = st(Wide, 820, 34, 38, -.015f),
    headlineLarge = st(Wide, 820, 30, 36, -.01f), headlineMedium = st(Wide, 820, 26, 32, -.01f), headlineSmall = st(WideSoft, 660, 22, 28),
    titleLarge = st(WideSoft, 660, 20, 26), titleMedium = st(T600, 620, 16, 22), titleSmall = st(T600, 620, 14, 20),
    bodyLarge = st(T400, 410, 16, 23), bodyMedium = st(T400, 410, 14, 20), bodySmall = st(T400, 410, 12, 17),
    labelLarge = st(T600, 620, 14, 20), labelMedium = st(T500, 520, 12, 16), labelSmall = st(T500, 520, 11, 15),
)

private fun Typography.scaled(factor: Float) = copy(
    displayLarge = displayLarge.scaleText(factor), displayMedium = displayMedium.scaleText(factor), displaySmall = displaySmall.scaleText(factor),
    headlineLarge = headlineLarge.scaleText(factor), headlineMedium = headlineMedium.scaleText(factor), headlineSmall = headlineSmall.scaleText(factor),
    titleLarge = titleLarge.scaleText(factor), titleMedium = titleMedium.scaleText(factor), titleSmall = titleSmall.scaleText(factor),
    bodyLarge = bodyLarge.scaleText(factor), bodyMedium = bodyMedium.scaleText(factor), bodySmall = bodySmall.scaleText(factor),
    labelLarge = labelLarge.scaleText(factor), labelMedium = labelMedium.scaleText(factor), labelSmall = labelSmall.scaleText(factor),
)

private fun TextStyle.scaleText(factor: Float) = copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)

val LocalCalm = staticCompositionLocalOf { false }
val LocalDark = staticCompositionLocalOf { false }

/** Цвета качества пинга, подстроенные под светлую/тёмную схему. */
@Composable fun quality(ms: Int): Pair<Color, Color> {
    val dark = LocalDark.current
    return when {
        ms <= 0 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ms < 160 -> if (dark) Color(0xFF17462B) to Color(0xFFA5F2BF) else Color(0xFFBFF3CF) to Color(0xFF0B3D21)
        ms < 400 -> if (dark) Color(0xFF4A3B08) to Color(0xFFFBE08A) else Color(0xFFFCE9A9) to Color(0xFF463600)
        else -> if (dark) Color(0xFF552B12) to Color(0xFFFFC9A8) else Color(0xFFFFD9C2) to Color(0xFF52240A)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun LazTheme(s: Settings, dark: Boolean = isDark(s), content: @Composable () -> Unit) {
    val tv = rememberTv()
    CompositionLocalProvider(LocalCalm provides s.calm, LocalDark provides dark, LocalTv provides tv) {
        MaterialExpressiveTheme(
            colorScheme = rememberScheme(s, dark), typography = remember(s.fontScale, tv) { LazType.scaled((s.fontScale * if (tv) 1.2f else 1f).coerceIn(.8f, 1.45f)) },
            motionScheme = if (s.calm) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(36.dp)),
            content = content,
        )
    }
}
