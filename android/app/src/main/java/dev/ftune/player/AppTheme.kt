package dev.ftune.player

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/**
 * Темы оформления. Светлый / тёмный режим переключается отдельно и работает в любой теме:
 * у каждой темы есть и светлая, и тёмная палитра.
 */
enum class AppTheme(val id: String, private val titleKey: String, private val descriptionKey: String) {
    /** Прежнее оформление приложения — тема по умолчанию. */
    CLASSIC("classic", "Классическая", "Цвета обоев (Android 12+). По умолчанию"),
    /** Все темы по очереди: цвета очень медленно перетекают из одной палитры в другую. */
    DYNAMIC("dynamic", "Динамичная", "Все темы плавно сменяют друг друга"),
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
    DUSK("dusk", "Сумерки", "Синий, фиолетовый и розовый закат"),
    AURORA("aurora", "Аврора", "Зелёное и фиолетовое полярное сияние"),
    LAVA("lava", "Лава", "Раскалённый красный и оранжевый"),
    CANDY("candy", "Конфета", "Розовая сладкая вата и бирюза"),
    SAND("sand", "Песок", "Тёплые дюны и терракота"),
    STEEL("steel", "Сталь", "Холодный металл и голубой"),
    ORCHID("orchid", "Орхидея", "Пурпур и нежный розовый"),
    LIME("lime", "Лайм", "Кислотный зелёный на тёмном"),
    SKY("sky", "Небо", "Рассвет над облаками"),
    WINE("wine", "Вино", "Бордо и тёмная слива"),
    CHERRY("cherry", "Вишня", "Тёмная вишня и нежный розовый"),
    PLUM("plum", "Слива", "Сочный пурпур и ягодный розовый"),
    CYBER("cyber", "Киберпанк", "Жёлтый, циан и маджента на чёрном"),
    GALAXY("galaxy", "Галактика", "Космос: индиго, пурпур и звёзды"),
    SAGE("sage", "Шалфей", "Спокойный серо-зелёный"),
    INDIGO("indigo", "Индиго", "Глубокий индиго и лазурь"),
    TEAL("teal", "Бирюза", "Морская бирюза и коралл"),
    AMBER("amber", "Янтарь", "Тёплый янтарь и дым"),
    SMOKE("smoke", "Дым", "Тёплый серый и мягкий белый"),
    PEACH("peach", "Персик", "Персик, абрикос и сливки"),
    LAVENDER("lavender", "Лаванда", "Лавандовое поле и серебро"),
    EMBER("ember", "Угли", "Чёрный уголь и тлеющий оранжевый"),
    GLACIER("glacier", "Ледник", "Голубой лёд и белоснежный"),
    TOKYO("tokyo", "Токио", "Ночной город: синий, розовый и янтарь"),
    EMERALD("emerald", "Изумруд", "Глубокий изумруд и золото"),
    SAPPHIRE("sapphire", "Сапфир", "Насыщенный синий и серебро"),
    BLUSH("blush", "Румянец", "Пыльная роза и беж"),
    CITRUS("citrus", "Цитрус", "Лимон, грейпфрут и свежий лист"),
    CHOCOLATE("chocolate", "Шоколад", "Тёмный шоколад и карамель"),
    DAWN("dawn", "Рассвет", "Розовое золото и небо на заре"),
    BERRY("berry", "Ягоды", "Малина, черника и ежевика"),
    CUSTOM("custom", "Своя", "Ваш цвет акцента");

    /** Название и описание на текущем языке: переводятся при показе, а не один раз при запуске. */
    val title: String get() = tr(titleKey)
    val description: String get() = tr(descriptionKey)

    companion object {
        fun byId(id: String?): AppTheme = values().firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** «Классическая» на Android 12+ берёт цвета обоев (Material You), как и раньше; остальные темы — свои палитры. */
fun appColorScheme(theme: AppTheme, dark: Boolean, ctx: android.content.Context? = null): ColorScheme = when (theme) {
    AppTheme.CUSTOM -> CustomColors.colors.let { (bg, accent, second) ->
        // Светлый/тёмный режим задаётся общим переключателем: фон сохраняет оттенок выбранного цвета,
        // а акценты подстраиваются по яркости, чтобы читаться на этом фоне.
        val original = Color(bg)
        val background = when {
            dark && original.luminance() > 0.05f -> lerp(original, Color.Black, 0.85f)
            !dark && original.luminance() < 0.75f -> lerp(original, Color.White, 0.90f)
            else -> original
        }
        fun readable(argb: Long): Long {
            val c = Color(argb)
            return when {
                dark && c.luminance() < 0.15f -> lerp(c, Color.White, 0.45f)
                !dark && c.luminance() > 0.30f -> lerp(c, Color.Black, 0.35f)
                else -> c
            }.argbLong()
        }
        palette(
            dark,
            background.argbLong(),
            if (dark) 0xFFF4F4F6 else 0xFF17171B,
            readable(accent),
            readable(second),
            readable(accent)
        )
    }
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
    AppTheme.AURORA -> if (dark)
        palette(true, 0xFF08171A, 0xFFE0F5EE, 0xFF4DF0B0, 0xFF9A7CFF, 0xFF4FC3F7)
    else
        palette(false, 0xFFEAF7F3, 0xFF0A2420, 0xFF0B8F66, 0xFF6B4FD0, 0xFF1B87B8)
    AppTheme.LAVA -> if (dark)
        palette(true, 0xFF1A0B08, 0xFFFFE8DC, 0xFFFF6A2B, 0xFFFF3D3D, 0xFFFFC04D)
    else
        palette(false, 0xFFFFF0E8, 0xFF2A0F08, 0xFFC23B00, 0xFFB3202A, 0xFF9A6A00)
    AppTheme.CANDY -> if (dark)
        palette(true, 0xFF221028, 0xFFFFE9F6, 0xFFFF7ACB, 0xFF7AE8F0, 0xFFFFE27A)
    else
        palette(false, 0xFFFFF0FA, 0xFF361440, 0xFFC21F8E, 0xFF16899A, 0xFF9B7C00)
    AppTheme.SAND -> if (dark)
        palette(true, 0xFF1B1710, 0xFFF2E8D5, 0xFFE0B26B, 0xFFC98A6B, 0xFF9FB58A)
    else
        palette(false, 0xFFF7F0E1, 0xFF2B2314, 0xFF9A6A1A, 0xFFA45C3E, 0xFF5E7A45)
    AppTheme.STEEL -> if (dark)
        palette(true, 0xFF10151B, 0xFFE6ECF2, 0xFF7FB2E5, 0xFF9AA8B8, 0xFF6FD0C4)
    else
        palette(false, 0xFFEEF2F6, 0xFF141B24, 0xFF2C65A0, 0xFF5A6B7D, 0xFF1E8C80)
    AppTheme.ORCHID -> if (dark)
        palette(true, 0xFF1D0F22, 0xFFF7E8FA, 0xFFD97BFF, 0xFFFF9BD0, 0xFF9BA8FF)
    else
        palette(false, 0xFFFAF0FC, 0xFF2D1334, 0xFF9A2FC4, 0xFFC23A86, 0xFF4A5BC4)
    AppTheme.LIME -> if (dark)
        palette(true, 0xFF10150A, 0xFFEBF5D8, 0xFFB8F23A, 0xFF7ED957, 0xFFF2E24A)
    else
        palette(false, 0xFFF2F8E4, 0xFF1A2308, 0xFF4F7A00, 0xFF2F8A3A, 0xFF8A7A00)
    AppTheme.SKY -> if (dark)
        palette(true, 0xFF0F1A2E, 0xFFE8F1FF, 0xFF6FB6FF, 0xFFFFB38A, 0xFFB7A6FF)
    else
        palette(false, 0xFFEAF4FF, 0xFF0F2038, 0xFF1565C0, 0xFFC75A2A, 0xFF6A55C9)
    AppTheme.WINE -> if (dark)
        palette(true, 0xFF1C0A14, 0xFFF5E1EA, 0xFFE0517D, 0xFFB57BC9, 0xFFE8B36B)
    else
        palette(false, 0xFFF8ECF0, 0xFF2A0C1A, 0xFF9C1F4A, 0xFF7C3FA0, 0xFF9A6410)
    AppTheme.CHERRY -> if (dark)
        palette(true, 0xFF1A0A0E, 0xFFFBE6E8, 0xFFFF5C73, 0xFFE8A0AE, 0xFFF2C078)
    else
        palette(false, 0xFFFBEEF0, 0xFF2B0B12, 0xFFB3183A, 0xFF8A4A5A, 0xFF9A6A10)
    AppTheme.PLUM -> if (dark)
        palette(true, 0xFF150B22, 0xFFF0E6FA, 0xFFC48BF2, 0xFFF29BC4, 0xFFE6C27A)
    else
        palette(false, 0xFFF5EEFB, 0xFF1E0F2E, 0xFF7A2DB0, 0xFFB02F72, 0xFF8A6410)
    AppTheme.CYBER -> if (dark)
        palette(true, 0xFF0A0A10, 0xFFF2F2E0, 0xFFFFE600, 0xFF00E5FF, 0xFFFF2E93)
    else
        palette(false, 0xFFF7F6E6, 0xFF15140A, 0xFF8F7C00, 0xFF00809A, 0xFFC2155F)
    AppTheme.GALAXY -> if (dark)
        palette(true, 0xFF0A0820, 0xFFEDE9FF, 0xFF9D8CFF, 0xFFFF7ED8, 0xFF5CE1FF)
    else
        palette(false, 0xFFF1EEFF, 0xFF140F33, 0xFF4A38C9, 0xFFB32F94, 0xFF0E86A6)
    AppTheme.SAGE -> if (dark)
        palette(true, 0xFF141A16, 0xFFE4EBE2, 0xFFA5C4A0, 0xFFB7B49A, 0xFF8FB8B0)
    else
        palette(false, 0xFFEFF3EC, 0xFF1B241C, 0xFF4F7A4A, 0xFF7A7650, 0xFF3F7A70)
    AppTheme.INDIGO -> if (dark)
        palette(true, 0xFF0F1230, 0xFFE8EAFF, 0xFF8C9EFF, 0xFF5CC8FF, 0xFFC3B1FF)
    else
        palette(false, 0xFFEFF0FF, 0xFF14173A, 0xFF3A44C4, 0xFF0B7FB0, 0xFF7B5BC9)
    AppTheme.TEAL -> if (dark)
        palette(true, 0xFF071C1E, 0xFFDDF4F2, 0xFF2FD4C4, 0xFFFF8A75, 0xFFF2D27A)
    else
        palette(false, 0xFFE8F6F5, 0xFF0A2427, 0xFF0A8A82, 0xFFC4503A, 0xFF9A7A12)
    AppTheme.AMBER -> if (dark)
        palette(true, 0xFF1C1408, 0xFFFFEFD0, 0xFFFFB300, 0xFFD9A066, 0xFFFF7043)
    else
        palette(false, 0xFFFFF4DC, 0xFF2B1D05, 0xFF9A6A00, 0xFF7C5A33, 0xFFC24A1A)
    AppTheme.SMOKE -> if (dark)
        palette(true, 0xFF161616, 0xFFEDEBE8, 0xFFC9C4BC, 0xFF9A958E, 0xFFE0B98A)
    else
        palette(false, 0xFFF3F1EE, 0xFF1E1D1B, 0xFF5E5A54, 0xFF7A756D, 0xFF9A6B2E)
    AppTheme.PEACH -> if (dark)
        palette(true, 0xFF241512, 0xFFFFEDE3, 0xFFFFA68A, 0xFFFFCB8A, 0xFFF28CA8)
    else
        palette(false, 0xFFFFF1EA, 0xFF33180F, 0xFFC4492A, 0xFF9A6020, 0xFFB03A60)
    AppTheme.LAVENDER -> if (dark)
        palette(true, 0xFF1A1626, 0xFFF1ECFA, 0xFFB9A3F0, 0xFF9FB4E8, 0xFFE6B8E0)
    else
        palette(false, 0xFFF4F0FB, 0xFF221B33, 0xFF6B52B8, 0xFF4A6AA8, 0xFFA24A92)
    AppTheme.EMBER -> if (dark)
        palette(true, 0xFF0E0B0A, 0xFFF0E4DC, 0xFFFF7A33, 0xFFE0503A, 0xFFFFB04D)
    else
        palette(false, 0xFFF5EEEA, 0xFF1F1411, 0xFFC24A0A, 0xFFB03020, 0xFF9A6410)
    AppTheme.GLACIER -> if (dark)
        palette(true, 0xFF0B1820, 0xFFEAF6FB, 0xFF9FE3FF, 0xFF7FB8D6, 0xFFB8F0E6)
    else
        palette(false, 0xFFF2FAFD, 0xFF0E2430, 0xFF0F7FA8, 0xFF3F7490, 0xFF2A9A86)
    AppTheme.TOKYO -> if (dark)
        palette(true, 0xFF0D1024, 0xFFEDEBFA, 0xFFFF6FA5, 0xFF5AB8FF, 0xFFFFC857)
    else
        palette(false, 0xFFF3F2FC, 0xFF151833, 0xFFC22A6C, 0xFF1B72B8, 0xFF9A6C00)
    AppTheme.EMERALD -> if (dark)
        palette(true, 0xFF08190F, 0xFFE0F4E6, 0xFF2ECC71, 0xFFD4B24C, 0xFF7FD8B0)
    else
        palette(false, 0xFFEAF6EE, 0xFF0C2214, 0xFF0E7A3E, 0xFF8A6D10, 0xFF2A8A68)
    AppTheme.SAPPHIRE -> if (dark)
        palette(true, 0xFF08142E, 0xFFE6EEFF, 0xFF5B8CFF, 0xFFB4C4E0, 0xFF4DD0E1)
    else
        palette(false, 0xFFEBF1FF, 0xFF0B1A3D, 0xFF1E4FD0, 0xFF55698C, 0xFF0E8A9A)
    AppTheme.BLUSH -> if (dark)
        palette(true, 0xFF221618, 0xFFF8E8E6, 0xFFE8A0A8, 0xFFD9B8A0, 0xFFB8C8A8)
    else
        palette(false, 0xFFFAEFEC, 0xFF2E1A1C, 0xFFA84856, 0xFF8A6A52, 0xFF5E7A4A)
    AppTheme.CITRUS -> if (dark)
        palette(true, 0xFF17180A, 0xFFF7F5D2, 0xFFFFD93D, 0xFFFF8A4C, 0xFF8FD14F)
    else
        palette(false, 0xFFFBF9DE, 0xFF232408, 0xFF8A7400, 0xFFC2551A, 0xFF4A8A12)
    AppTheme.CHOCOLATE -> if (dark)
        palette(true, 0xFF1A100C, 0xFFF2E2D6, 0xFFD28B52, 0xFFA8765C, 0xFFE6B87A)
    else
        palette(false, 0xFFF3E8DF, 0xFF2A1810, 0xFF8A4A1E, 0xFF6E4A3A, 0xFFA8741E)
    AppTheme.DAWN -> if (dark)
        palette(true, 0xFF1E1426, 0xFFFFEEF0, 0xFFFFA5A5, 0xFFFFD08A, 0xFF9CC8FF)
    else
        palette(false, 0xFFFFF2F0, 0xFF2D1A33, 0xFFC24A5A, 0xFF9A6A18, 0xFF2F6EB8)
    AppTheme.BERRY -> if (dark)
        palette(true, 0xFF1A0E22, 0xFFF6E6F7, 0xFFE0489F, 0xFF7B7BFF, 0xFFB06AD9)
    else
        palette(false, 0xFFF9EDFA, 0xFF2A1233, 0xFFB0186E, 0xFF4545C9, 0xFF8A3FB0)
    AppTheme.DYNAMIC -> appColorScheme(dynamicCycle[0], dark)
}

/** Мягко скруглённые панели у «нежных» тем, у остальных — стандартные формы. */
fun appShapes(theme: AppTheme): Shapes = when (theme) {
    AppTheme.PASTEL, AppTheme.SAKURA, AppTheme.VIOLET,
    AppTheme.PEACH, AppTheme.BLUSH, AppTheme.LAVENDER, AppTheme.DAWN -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(30.dp)
    )
    else -> Shapes()
}


/** Темы, между которыми гуляет «Динамичная». */
val dynamicCycle: List<AppTheme> = AppTheme.values().filter { it != AppTheme.CLASSIC && it != AppTheme.DYNAMIC && it != AppTheme.CUSTOM }

/** Как часто «Динамичная» тема переходит к следующей палитре, и сколько длится сам переход. */
const val DYNAMIC_PERIOD_MS = 45_000L
const val DYNAMIC_FADE_MS = 8_000

/** Палитра, которую «Динамичная» тема показывает сейчас: меняется раз в [periodMs], пока [active]. */
@androidx.compose.runtime.Composable
fun rememberDynamicTheme(active: Boolean, periodMs: Long = DYNAMIC_PERIOD_MS): AppTheme {
    var i by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableIntStateOf(kotlin.random.Random.nextInt(dynamicCycle.size))
    }
    androidx.compose.runtime.LaunchedEffect(active, periodMs) {
        if (!active) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(periodMs)
            i = (i + 1) % dynamicCycle.size
        }
    }
    return dynamicCycle[i]
}

/** Плавный переход между темами: каждый цвет схемы меняется за ~350 мс. */
@androidx.compose.runtime.Composable
fun animatedScheme(t: ColorScheme, durationMs: Int = 350): ColorScheme {
    val spec = androidx.compose.animation.core.tween<Color>(durationMs)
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

/** Обычный ARGB. Color.value брать нельзя: это внутренняя упаковка, из неё получается прозрачный цвет. */
private fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL
