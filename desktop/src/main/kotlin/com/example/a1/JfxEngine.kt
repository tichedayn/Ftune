package com.example.a1

import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Запуск JavaFX без окон: нужен только его медиадвижок. Всё вшито в приложение. */
object JfxRuntime {
    val ready: Boolean by lazy {
        try {
            val latch = CountDownLatch(1)
            try {
                Platform.startup {
                    Platform.setImplicitExit(false)
                    latch.countDown()
                }
            } catch (_: IllegalStateException) {
                latch.countDown() // уже запущен
            }
            latch.await(8, TimeUnit.SECONDS)
        } catch (_: Throwable) {
            false
        }
    }

    fun run(block: () -> Unit) {
        if (Platform.isFxApplicationThread()) block() else Platform.runLater(block)
    }

    fun shutdown() {
        try { Platform.exit() } catch (_: Throwable) {}
    }
}

/** mp3, m4a/aac, wav, aiff — встроенными кодеками JavaFX Media. */
class JfxEngine : AudioEngine {
    override val name = "JavaFX"
    override val available: Boolean get() = JfxRuntime.ready
    override var listener: EngineListener? = null

    @Volatile private var mp: MediaPlayer? = null
    @Volatile private var pos = 0L
    @Volatile private var len = -1L
    @Volatile private var playing = false
    @Volatile private var volume = 100

    override fun supports(file: File) = file.extension.lowercase() in EXT

    override val isPlaying: Boolean get() = playing
    override val position: Long get() = pos
    override val length: Long get() = len

    override fun load(file: File, autoPlay: Boolean) = JfxRuntime.run {
        disposeCurrent()
        pos = 0L
        len = -1L
        try {
            val media = Media(file.toURI().toString())
            val p = MediaPlayer(media)
            p.volume = volume / 100.0
            val refreshLen = Runnable {
                if (mp === p) {
                    val d = p.totalDuration
                    val ms = if (d == null || d.isUnknown || d.isIndefinite) -1L else d.toMillis().toLong()
                    // у mp3 без точного заголовка длительность уточняется по ходу чтения файла
                    if (ms > 0 || len <= 0) len = ms
                }
            }
            p.setOnReady(refreshLen)
            p.totalDurationProperty().addListener(ChangeListener<Duration> { _, _, _ -> refreshLen.run() })
            p.currentTimeProperty().addListener(ChangeListener<Duration> { _, _, t ->
                if (mp === p && t != null) pos = t.toMillis().toLong()
            })
            p.setOnPlaying {
                if (mp === p) {
                    playing = true
                    listener?.onPlaying(this@JfxEngine)
                }
            }
            p.setOnPaused {
                if (mp === p) {
                    playing = false
                    listener?.onPaused(this@JfxEngine)
                }
            }
            p.setOnEndOfMedia {
                if (mp === p) {
                    playing = false
                    listener?.onFinished(this@JfxEngine)
                }
            }
            val fail = Runnable {
                if (mp === p) {
                    playing = false
                    listener?.onError(this@JfxEngine)
                }
            }
            p.setOnError(fail)
            media.setOnError(fail)
            mp = p
            if (autoPlay) p.play()
        } catch (_: Throwable) {
            mp = null
            playing = false
            listener?.onError(this@JfxEngine)
        }
    }

    private fun disposeCurrent() {
        val p = mp
        mp = null // события старого плеера после этого игнорируются
        playing = false
        try {
            p?.stop()
            p?.dispose()
        } catch (_: Throwable) {}
    }

    override fun resume() = JfxRuntime.run { mp?.play() ?: Unit }
    override fun pause() = JfxRuntime.run { mp?.pause() ?: Unit }
    override fun stop() = JfxRuntime.run { disposeCurrent() }

    override fun stopBlocking() {
        if (Platform.isFxApplicationThread()) {
            disposeCurrent()
            return
        }
        val latch = CountDownLatch(1)
        try {
            Platform.runLater {
                try { disposeCurrent() } finally { latch.countDown() }
            }
            latch.await(3, TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
    }

    override fun seek(ms: Long) {
        pos = ms
        JfxRuntime.run { mp?.seek(Duration.millis(ms.toDouble())) }
    }

    override fun setVolume(v: Int) {
        volume = v.coerceIn(0, 100)
        JfxRuntime.run { mp?.volume = volume / 100.0 }
    }

    override fun release() = JfxRuntime.run { disposeCurrent() }

    companion object {
        private val EXT = setOf("mp3", "m4a", "aac", "wav", "aif", "aiff")
    }
}
