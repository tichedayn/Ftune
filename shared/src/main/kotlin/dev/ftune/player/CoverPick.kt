package dev.ftune.player

import java.io.File
import kotlin.random.Random

/**
 * Какие обложки показывать на иконке плейлиста / «Вся библиотека».
 *
 * Выбор случайный, но зависит только от [seed], который меняется при каждом новом заходе
 * в приложение (запуск на ПК, новое открытие на Android). Поэтому, пока приложение открыто,
 * переключение вкладок, прокрутка и добавление треков не перемешивают обложки заново.
 */
object CoverPick {
    @Volatile
    var seed: Long = Random.nextLong()

    fun renew() { seed = Random.nextLong() }

    fun pick(covers: List<File>, count: Int = 4): List<File> {
        val s = seed
        return covers.distinct()
            .sortedBy { Random(s xor it.path.hashCode().toLong()).nextLong() }
            .take(count)
    }
}
