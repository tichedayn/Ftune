package dev.ftune.player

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
    /** Перемотка, запрошенная до готовности плеера (например, возврат на сохранённую секунду). */
    @Volatile private var pendingSeek = -1L
    @Volatile private var levelV = 0f
    /**
     * Чего хочет пользователь: играть или стоять. У JavaFX MediaPlayer пауза, пришедшая сразу после play()
     * (пока статус ещё не стал PLAYING), молча теряется — при частых нажатиях трек шёл дальше.
     * Поэтому по событиям PLAYING / PAUSED состояние сверяется с желаемым и при расхождении исправляется.
     */
    @Volatile private var want = false

    override fun supports(file: File) = file.extension.lowercase() in EXT

    override val isPlaying: Boolean get() = playing
    override val position: Long get() = pos
    override val length: Long get() = len
    override val level: Float get() = levelV

    override fun load(file: File, autoPlay: Boolean) = JfxRuntime.run {
        disposeCurrent()
        want = autoPlay
        pos = 0L
        len = -1L
        pendingSeek = -1L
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
            p.setOnReady {
                refreshLen.run()
                val want = pendingSeek
                if (mp === p && want >= 0L) {
                    pendingSeek = -1L
                    try { p.seek(Duration.millis(want.toDouble())) } catch (_: Throwable) {}
                }
            }
            p.totalDurationProperty().addListener(ChangeListener<Duration> { _, _, _ -> refreshLen.run() })
            p.currentTimeProperty().addListener(ChangeListener<Duration> { _, _, t ->
                if (mp === p && t != null) pos = t.toMillis().toLong()
            })
            // спектр для «пульса»: только бас. 512 полос по ~43 Гц: полосы 1–3 (≈43–172 Гц) — бочка и бас-гитара,
            // нулевая (постоянная составляющая, гул) и четвёртая (низ голоса) идут с малым весом.
            // Линейная амплитуда — чтобы удары были резкими.
            try {
                p.audioSpectrumNumBands = 512
                p.audioSpectrumInterval = 0.02
                p.setAudioSpectrumListener { _, _, mags, _ ->
                    if (mp === p && mags.size >= 5) {
                        fun amp(db: Float) = (Math.pow(10.0, db / 20.0).toFloat() - 0.001f).coerceIn(0f, 1f)
                        levelV = (0.25f * amp(mags[0]) + amp(mags[1]) + amp(mags[2]) + 0.7f * amp(mags[3]) +
                                0.2f * amp(mags[4])) / 3.15f
                    }
                }
            } catch (_: Throwable) {}
            p.setOnPlaying {
                if (mp === p) {
                    if (!want) { // пауза успела прийти раньше, чем плеер начал играть
                        try { p.pause() } catch (_: Throwable) {}
                        return@setOnPlaying
                    }
                    playing = true
                    listener?.onPlaying(this@JfxEngine)
                }
            }
            p.setOnPaused {
                if (mp === p) {
                    if (want) { // «играть» пришло раньше, чем плеер встал на паузу
                        try { p.play() } catch (_: Throwable) {}
                        return@setOnPaused
                    }
                    playing = false
                    levelV = 0f
                    listener?.onPaused(this@JfxEngine)
                }
            }
            p.setOnEndOfMedia {
                if (mp === p) {
                    want = false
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
        want = false
        playing = false
        try {
            p?.stop()
            p?.dispose()
        } catch (_: Throwable) {}
    }

    override fun resume() {
        want = true
        JfxRuntime.run { mp?.play() }
    }

    override fun pause() {
        want = false
        JfxRuntime.run { mp?.pause() }
    }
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
        JfxRuntime.run {
            val p = mp ?: return@run
            val st = p.status
            if (st == MediaPlayer.Status.UNKNOWN || st == MediaPlayer.Status.HALTED) {
                pendingSeek = ms // плеер ещё не готов — перемотаем, как только будет готов
            } else {
                p.seek(Duration.millis(ms.toDouble()))
            }
        }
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
