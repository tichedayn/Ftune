package dev.ftune.player

import java.io.File

/** События движка. Вызываются из любого потока. */
interface EngineListener {
    fun onPlaying(e: AudioEngine)
    fun onPaused(e: AudioEngine)
    fun onFinished(e: AudioEngine)
    fun onError(e: AudioEngine)
}

/**
 * Один «звуковой движок» под QueuePlayer. Очередь, повтор и перемешивание живут в QueuePlayer,
 * движок умеет только играть один файл.
 *
 * Движки идут по приоритету: JavaFX (mp3, m4a, aac, wav) → JavaSound (flac, ogg) → VLC (всё остальное,
 * только если установлен). Первые два вшиты в приложение и ничего не требуют от системы.
 */
interface AudioEngine {
    val name: String
    val available: Boolean
    fun supports(file: File): Boolean
    var listener: EngineListener?

    val isPlaying: Boolean
    /** Позиция и длительность в мс; длительность <= 0 — пока неизвестна. */
    val position: Long
    val length: Long
    /** Текущий уровень звука 0..1 (для «пульса» в большом плеере). Если движок не умеет — 0. */
    val level: Float get() = 0f

    fun load(file: File, autoPlay: Boolean)
    /**
     * Кроссфейд: текущий трек затухает [fadeMs] мс, [file] одновременно нарастает.
     * false — движок так не умеет (или сейчас ничего не играет): тогда вызывающий делает обычный [load].
     */
    fun crossfadeTo(file: File, fadeMs: Long): Boolean = false
    fun resume()
    fun pause()
    fun stop()
    /** Остановить и дождаться, пока файл будет закрыт (нужно перед удалением файла на Windows). */
    fun stopBlocking() = stop()
    fun seek(ms: Long)
    /** 0..100 */
    fun setVolume(v: Int)
    fun release()
}
