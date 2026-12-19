package dev.ftune.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale


private var languageOverride: String by mutableStateOf("system")

/** Выбор языка интерфейса: system, ru или en. */
fun setAppLanguage(language: String) {
    languageOverride = language.takeIf { it in setOf("system", "ru", "en") } ?: "system"
}

fun currentAppLanguage(): String = languageOverride

/** Язык берётся из настроек или системы. {0}, {1}… заменяются аргументами. */
fun tr(text: String, vararg args: Any?): String {
    val systemRussian = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
    val useRussian = when (languageOverride) {
        "ru" -> true
        "en" -> false
        else -> systemRussian
    }
    var result = if (useRussian) text else EN[text] ?: text
    args.forEachIndexed { i, a -> result = result.replace("{$i}", a.toString()) }
    return result
}
