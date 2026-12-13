package dev.ftune.player

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * Темы оформления. Светлый / тёмный режим переключается отдельно и работает в любой теме:
 * у каждой темы есть и светлая, и тёмная палитра.
 */
enum class AppTheme(val id: String, val title: String, val description: String) {
    /** Прежнее оформление приложения — тема по умолчанию. */
    CLASSIC("classic", "Классическая", "Цвета обоев (Android 12+). По умолчанию"),
    OLIVE("olive", "Олива", "Мох, олива и чёрная вишня"),
    VIOLET("violet", "Фиалка", "Лавандовые и фиолетовые тона"),
    SUNSET("sunset", "Закат", "Янтарь, коралл и сливовый"),
    PASTEL("pastel", "Пастель", "Нежные голубой, сирень и мята"),
    OCEAN("ocean", "Океан", "Глубокий синий и бирюза"),
    SAKURA("sakura", "Сакура", "Розовый и тёплые оттенки"),
    GRAPHITE("graphite", "Графит", "Строгий серый с оранжевым"),
    COFFEE("coffee", "Кофе", "Тёплые коричневые и сливки"),
    FOREST("forest", "Лес", "Хвоя, мох и золотистый"),
    NEON("neon", "Неон", "Тёмный фон и яркие акценты"),
    RUBY("ruby", "Рубин", "Глубокий красный и тёплые оттенки"),
    ARCTIC("arctic", "Арктика", "Лёд и холодный голубой"),
    HONEY("honey", "Мёд", "Золото и тёплый серый"),
    MIDNIGHT("midnight", "Полночь", "Чёрный фон (AMOLED) и синий акцент"),
    MINT("mint", "Мята", "Свежий зелёный с бирюзой"),
    TANGERINE("tangerine", "Мандарин", "Яркий оранжевый и сливочный"),
    DUSK("dusk", "Сумерки", "Синий, фиолетовый и розовый закат");

    companion object {
        fun byId(id: String?): AppTheme = values().firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** «Классическая» на Android 12+ берёт цвета обоев (Material You), как и раньше; остальные темы — свои палитры. */
fun appColorScheme(theme: AppTheme, dark: Boolean, ctx: android.content.Context? = null): ColorScheme = when (theme) {
    AppTheme.CLASSIC -> when {
        ctx != null && android.os.Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    AppTheme.OLIVE -> if (dark)
        palette(true, 0xFF1F0F19, 0xFFEDEDDA, 0xFFA9BE3C, 0xFFD9A6BE, 0xFF7B8D1F)
    else
        palette(false, 0xFFEDEDDA, 0xFF2A1320, 0xFF667714, 0xFF7A4A63, 0xFF8E9F2E)
    AppTheme.VIOLET -> if (dark)
        palette(true, 0xFF181328, 0xFFF5EFF9, 0xFFA99BD1, 0xFFD7C9EC, 0xFF7162A0)
    else
        palette(false, 0xFFF5EFF9, 0xFF211B35, 0xFF5B4A93, 0xFF7162A0, 0xFF8E7CC3)
    AppTheme.SUNSET -> if (dark)
        palette(true, 0xFF241024, 0xFFFFEBC7, 0xFFFFB45E, 0xFFEF7950, 0xFFE0706F)
    else
        palette(false, 0xFFFFF1D6, 0xFF321C32, 0xFFB94C4B, 0xFF71304D, 0xFFD9622F)
    AppTheme.PASTEL -> if (dark)
        palette(true, 0xFF1B1E3D, 0xFFEEF0FF, 0xFFA4C6E9, 0xFFB8AEE3, 0xFFC7F3F6)
    else
        palette(false, 0xFFFEFDF9, 0xFF262A52, 0xFF6870B8, 0xFF8C80C9, 0xFF4FA9B8)
    AppTheme.OCEAN -> if (dark)
        palette(true, 0xFF061923, 0xFFDCEFF7, 0xFF4FC3E8, 0xFF8FBBD0, 0xFF5EE0C8)
    else
        palette(false, 0xFFEAF4F8, 0xFF0B2536, 0xFF0A7EA4, 0xFF3B6F85, 0xFF14998F)
    AppTheme.SAKURA -> if (dark)
        palette(true, 0xFF21101A, 0xFFFBE4EC, 0xFFFF8FB1, 0xFFE2AFC2, 0xFFFFB3A7)
    else
        palette(false, 0xFFFFF1F4, 0xFF3A1824, 0xFFC2255C, 0xFF9C5A73, 0xFFD9778A)
    AppTheme.GRAPHITE -> if (dark)
        palette(true, 0xFF121214, 0xFFECECEE, 0xFFFF8A3D, 0xFFA3A8B5, 0xFF6E7380)
    else
        palette(false, 0xFFF1F1F2, 0xFF1B1B1F, 0xFFC94F0A, 0xFF5A5F6B, 0xFF8A8F9C)
    AppTheme.COFFEE -> if (dark)
        palette(true, 0xFF1C130D, 0xFFF3E6D8, 0xFFD9A06B, 0xFFBFA58E, 0xFFE8C48F)
    else
        palette(false, 0xFFF6EEE4, 0xFF2E1F16, 0xFF8A5A36, 0xFF6F5A48, 0xFFB57A35)
    AppTheme.FOREST -> if (dark)
        palette(true, 0xFF0E1A14, 0xFFE1EFE6, 0xFF5FCB8A, 0xFF9DBFA9, 0xFFD1C27A)
    else
        palette(false, 0xFFEDF5EF, 0xFF14261C, 0xFF1F7A4A, 0xFF547161, 0xFF9A8A2E)
    AppTheme.NEON -> if (dark)
        palette(true, 0xFF0B0B14, 0xFFEDEBFF, 0xFFB26BFF, 0xFF3EE6E0, 0xFFFF5FA8)
    else
        palette(false, 0xFFF6F3FF, 0xFF1A1233, 0xFF7A2FD6, 0xFF008F8A, 0xFFD0307F)
    AppTheme.RUBY -> if (dark)
        palette(true, 0xFF1A0F12, 0xFFF7E6E9, 0xFFFF5A6E, 0xFFD39AA2, 0xFFFFB86B)
    else
        palette(false, 0xFFFBEFF0, 0xFF2B1014, 0xFFB3122D, 0xFF7F4A52, 0xFFC9722A)
    AppTheme.ARCTIC -> if (dark)
        palette(true, 0xFF0D1620, 0xFFE8F3FA, 0xFF8CD3FF, 0xFFA9C4D6, 0xFFB7E3E0)
    else
        palette(false, 0xFFF0F7FB, 0xFF10222E, 0xFF1B6FA3, 0xFF55758A, 0xFF3C9A94)
    AppTheme.HONEY -> if (dark)
        palette(true, 0xFF17140A, 0xFFF6F0D6, 0xFFF2C94C, 0xFFCBBF8E, 0xFFE58F5B)
    else
        palette(false, 0xFFFBF7E4, 0xFF2A2406, 0xFF8F6D00, 0xFF6E6636, 0xFFB4561F)
    AppTheme.MIDNIGHT -> if (dark)
        palette(true, 0xFF000000, 0xFFE9E9EE, 0xFF7C9CFF, 0xFFA0A7BD, 0xFF6FE0C2)
    else
        palette(false, 0xFFF3F4F8, 0xFF101420, 0xFF2F4BC9, 0xFF566083, 0xFF0E8F73)
    AppTheme.MINT -> if (dark)
        palette(true, 0xFF0A1A18, 0xFFDDF5F0, 0xFF4ADBC4, 0xFF8FC4BA, 0xFFA8E6A0)
    else
        palette(false, 0xFFEBF8F5, 0xFF0C2622, 0xFF0B8A7A, 0xFF4A7F77, 0xFF4C9A44)
    AppTheme.TANGERINE -> if (dark)
        palette(true, 0xFF1B1008, 0xFFFFEAD6, 0xFFFF9A3D, 0xFFD9B48F, 0xFFFFD36B)
    else
        palette(false, 0xFFFFF3E6, 0xFF2E1A0A, 0xFFC25A00, 0xFF7C5A3A, 0xFF9B7A00)
    AppTheme.DUSK -> if (dark)
        palette(true, 0xFF14102A, 0xFFEAE6FF, 0xFF8E8CFF, 0xFFC79BE8, 0xFFFF8FB8)
    else
        palette(false, 0xFFF2F0FF, 0xFF1A1740, 0xFF4A45C9, 0xFF8447A8, 0xFFC2457E)
}

/** Мягко скруглённые панели у «нежных» тем, у остальных — стандартные формы. */
fun appShapes(theme: AppTheme): Shapes = when (theme) {
    AppTheme.PASTEL, AppTheme.SAKURA, AppTheme.VIOLET -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(30.dp)
    )
    else -> Shapes()
}


/** Плавный переход между темами: каждый цвет схемы меняется за ~350 мс. */
@androidx.compose.runtime.Composable
fun animatedScheme(t: ColorScheme): ColorScheme {
    val spec = androidx.compose.animation.core.tween<Color>(350)
    @androidx.compose.runtime.Composable
    fun a(c: Color): Color = androidx.compose.animation.animateColorAsState(c, spec, label = "theme").value
    return t.copy(
        primary = a(t.primary), onPrimary = a(t.onPrimary),
        primaryContainer = a(t.primaryContainer), onPrimaryContainer = a(t.onPrimaryContainer),
        secondary = a(t.secondary), onSecondary = a(t.onSecondary),
        secondaryContainer = a(t.secondaryContainer), onSecondaryContainer = a(t.onSecondaryContainer),
        tertiary = a(t.tertiary), onTertiary = a(t.onTertiary),
        tertiaryContainer = a(t.tertiaryContainer), onTertiaryContainer = a(t.onTertiaryContainer),
        background = a(t.background), onBackground = a(t.onBackground),
        surface = a(t.surface), onSurface = a(t.onSurface),
        surfaceVariant = a(t.surfaceVariant), onSurfaceVariant = a(t.onSurfaceVariant),
        surfaceTint = a(t.surfaceTint),
        inverseSurface = a(t.inverseSurface), inverseOnSurface = a(t.inverseOnSurface), inversePrimary = a(t.inversePrimary),
        error = a(t.error), onError = a(t.onError),
        errorContainer = a(t.errorContainer), onErrorContainer = a(t.onErrorContainer),
        outline = a(t.outline), outlineVariant = a(t.outlineVariant),
        surfaceContainerLowest = a(t.surfaceContainerLowest), surfaceContainerLow = a(t.surfaceContainerLow),
        surfaceContainer = a(t.surfaceContainer), surfaceContainerHigh = a(t.surfaceContainerHigh),
        surfaceContainerHighest = a(t.surfaceContainerHighest)
    )
}

private fun luminance(c: Color) = c.red * 0.2126f + c.green * 0.7152f + c.blue * 0.0722f

/** Тёмный или белый текст — смотря что контрастнее на этом фоне. */
private fun contentOn(bg: Color): Color {
    val l = luminance(bg)
    return if (l > 0.42f) Color(0xFF16121A) else Color.White
}

/**
 * Собирает полную схему Material из пяти цветов: фон, цвет текста, основной, второй и третий акценты.
 * Поверхности и контейнеры получаются подмешиванием цвета текста / акцента к фону.
 */
private fun palette(dark: Boolean, bgHex: Long, textHex: Long, primaryHex: Long, secondaryHex: Long, tertiaryHex: Long): ColorScheme {
    val bg = Color(bgHex)
    val text = Color(textHex)
    val primary = Color(primaryHex)
    val secondary = Color(secondaryHex)
    val tertiary = Color(tertiaryHex)
    val k = if (dark) 1.0f else 0.8f
    fun mixText(a: Float) = lerp(bg, text, a * k)
    val accentMix = if (dark) 0.30f else 0.20f
    val onVariant = lerp(text, bg, 0.30f)
    val err = if (dark) Color(0xFFFF6B5E) else Color(0xFFC62828)
    val errContainer = lerp(bg, err, if (dark) 0.30f else 0.18f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = contentOn(primary),
        primaryContainer = lerp(bg, primary, accentMix), onPrimaryContainer = text,
        secondary = secondary, onSecondary = contentOn(secondary),
        secondaryContainer = lerp(bg, secondary, accentMix), onSecondaryContainer = text,
        tertiary = tertiary, onTertiary = contentOn(tertiary),
        tertiaryContainer = lerp(bg, tertiary, accentMix), onTertiaryContainer = text,
        background = bg, onBackground = text,
        surface = bg, onSurface = text,
        surfaceVariant = mixText(0.10f), onSurfaceVariant = onVariant,
        surfaceTint = primary,
        inverseSurface = text, inverseOnSurface = bg, inversePrimary = lerp(primary, bg, 0.35f),
        error = err, onError = contentOn(err),
        errorContainer = errContainer, onErrorContainer = text,
        outline = mixText(0.45f), outlineVariant = mixText(0.18f),
        surfaceContainerLowest = if (dark) lerp(bg, Color.Black, 0.25f) else lerp(bg, Color.White, 0.6f),
        surfaceContainerLow = mixText(0.03f),
        surfaceContainer = mixText(0.06f),
        surfaceContainerHigh = mixText(0.09f),
        surfaceContainerHighest = mixText(0.12f)
    )
}
