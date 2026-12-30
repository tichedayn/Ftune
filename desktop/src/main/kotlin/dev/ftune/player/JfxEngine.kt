package dev.ftune.player

import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.scene.media.Media
import javafx.scene.media.EqualizerBand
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
        AppLog.logged("JfxEngine.shutdown") { Platform.exit() }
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
    @Volatile private var volume = DEFAULT_VOLUME
    /** Кроссфейд: уходящий плеер и коэффициент громкости нового (0..1). Трогаются только из потока JavaFX. */
    @Volatile private var fadeOut: MediaPlayer? = null
    @Volatile private var fadeInGain = 1.0
    @Volatile private var fadeToken = 0
    /** Файлы нового и уходящего плееров: у каждого своя поправка нормализации. */
    @Volatile private var curFile: File? = null
    @Volatile private var outFile: File? = null
    private fun vol(): Double = volumeGain(volume) * fadeInGain * Loudness.gain(curFile)
    /** Перемотка, запрошенная до готовности плеера (например, возврат на сохранённую секунду). */
    @Volatile private var pendingSeek = -1L
    /**
     * Уровень баса с меткой медиавремени. Раньше хранилось одно «последнее» значение, и пульс шёл по времени
     * прихода события, а не по тому, что сейчас слышно: любая задержка потока JavaFX/UI сдвигала вспышки.
     * Теперь спектр кладётся в кольцо вместе с timestamp, а читается по текущей позиции воспроизведения.
     */
    private val ringT = LongArray(RING)
    private val ringV = FloatArray(RING)
    private val ringM = FloatArray(RING) // средние частоты (голос)
    private var ringN = 0
    private var ringHead = 0 // куда писать следующим
    private val ringLock = Any()
    @Volatile private var posAtNs = 0L
    /**
     * Чего хочет пользователь: играть или стоять. У JavaFX MediaPlayer пауза, пришедшая сразу после play()
     * (пока статус ещё не стал PLAYING), молча теряется — при частых нажатиях трек шёл дальше.
     * Поэтому по событиям PLAYING / PAUSED состояние сверяется с желаемым и при расхождении исправляется.
     */
    @Volatile private var want = false
    /** Замер задержки старта (для журнала): когда нажали, когда пошли часы, когда появился звук. */
    @Volatile private var askedAt = 0L
    private var startNote = ""
    private var clockSeen = false
    private var soundSeen = false

    private fun mark(what: String, mediaMs: Long) {
        if (askedAt == 0L) return
        startNote += " $what=${(System.nanoTime() - askedAt) / 1_000_000}ms(at $mediaMs)"
        if (clockSeen && soundSeen) {
            AppLog.error("PlayStart", Throwable(startNote))
            askedAt = 0L
        }
    }

    private fun measureStart() {
        startNote = curFile?.extension.orEmpty()
        clockSeen = false
        soundSeen = false
        askedAt = System.nanoTime()
    }
    /**
     * Позиция, на которой поставили на паузу (мс), пока «играть» её не подтвердило; -1 — нет.
     * У JavaFX при частых «пауза / играть» часы медиа уходят вперёд (звук догоняет, а позиция прыгает),
     * поэтому перед каждым возобновлением плеер возвращается ровно на эту позицию.
     */
    @Volatile private var anchor = -1L
    @Volatile private var anchorAt = 0L

    /** Якорь живёт недолго: он нужен только пока идёт серия частых нажатий. */
    private fun anchorValid() = anchor >= 0L && System.nanoTime() - anchorAt < 1_500_000_000L

    override fun supports(file: File) = file.extension.lowercase() in EXT

    override val isPlaying: Boolean get() = playing
    override val position: Long get() = pos
    override val length: Long get() = len
    /** Позиция «прямо сейчас»: currentTime у JavaFX обновляется рывками, между обновлениями продолжаем по часам. */
    private fun playheadMs(): Long {
        val base = pos
        if (!playing) return base
        val since = ((System.nanoTime() - posAtNs) / 1_000_000L).coerceIn(0L, 80L)
        return base + since
    }

    private fun ringClear() {
        synchronized(ringLock) { ringN = 0; ringHead = 0 }
    }

    private fun ringPut(tMs: Long, v: Float, mid: Float) {
        synchronized(ringLock) {
        if (ringN > 0) {
            val last = ringT[(ringHead - 1 + RING) % RING]
            if (tMs < last - 150) { ringN = 0; ringHead = 0 } // перемотка назад — старые отсчёты не годятся
        }
        ringT[ringHead] = tMs
        ringV[ringHead] = v
        ringM[ringHead] = mid
        ringHead = (ringHead + 1) % RING
        if (ringN < RING) ringN++
        }
    }

    override val level: Float get() = heard(ringV)
    override val voice: Float get() = heard(ringM)

    private fun heard(ring: FloatArray): Float {
            val target = playheadMs() + PULSE_OFFSET_MS
            synchronized(ringLock) {
                if (ringN == 0) return 0f
                // идём от свежего к старому: берём последний отсчёт, который уже «наступил»
                var i = (ringHead - 1 + RING) % RING
                var left = ringN
                while (left > 0) {
                    if (ringT[i] <= target) {
                        // отсчёт старше 250 мс — это не «то, что играет», а остаток до паузы/перемотки
                        return if (target - ringT[i] > 250L) 0f else ring[i]
                    }
                    i = (i - 1 + RING) % RING
                    left--
                }
                return 0f
            }
        }

    /** Спектр для «пульса»: снимается только пока пульс включён в настройках. */
    private fun attachSpectrum(p: MediaPlayer) {
        if (!Pulse.enabled) { try { p.setAudioSpectrumListener(null) } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.attachSpectrum", loggedError) }; return }
        // только бас. 512 полос по ~43 Гц: полосы 1–3 (≈43–172 Гц) — бочка и бас-гитара,
        // нулевая (постоянная составляющая, гул) и четвёртая (низ голоса) идут с малым весом.
        // Линейная амплитуда — чтобы удары были резкими.
        try {
            p.audioSpectrumNumBands = 512
            p.audioSpectrumInterval = 0.02
            p.setAudioSpectrumListener { timestamp, _, mags, _ ->
                if (mp === p && mags.size >= 5) {
                    fun amp(db: Float) = (Math.pow(10.0, db / 20.0).toFloat() - 0.001f).coerceIn(0f, 1f)
                    val v = (0.25f * amp(mags[0]) + amp(mags[1]) + amp(mags[2]) + 0.7f * amp(mags[3]) +
                            0.2f * amp(mags[4])) / 3.15f
                    // примерно 300 Гц – 3,4 кГц
                    var mid = 0f
                    for (i in 7..minOf(79, mags.size - 1)) { val a = amp(mags[i]); mid += a * a }
                    ringPut((timestamp * 1000.0).toLong(), v, kotlin.math.sqrt(mid))
                    if (!soundSeen && mags.any { it > -50f }) { soundSeen = true; mark("sound", (timestamp * 1000.0).toLong()) }
                }
            }
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.attachSpectrum #2", loggedError) }
    }

    /** Эквалайзер JavaFX: свои полосы плеера получают усиление по ближайшим нашим частотам. */
    private fun applyEq(p: MediaPlayer) {
        try {
            val eq = p.audioEqualizer
            eq.isEnabled = AudioFx.eqEnabled
            val g = AudioFx.gains
            for (b in eq.bands) {
                b.gain = AudioFx.gainAt(b.centerFrequency, g).toDouble()
                    .coerceIn(EqualizerBand.MIN_GAIN, EqualizerBand.MAX_GAIN)
            }
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.applyEq", loggedError) }
    }

    init {
        AudioFx.listeners += {
            JfxRuntime.run {
                mp?.let { applyEq(it); it.volume = vol() }
                fadeOut?.let { applyEq(it) }
            }
        }
        Loudness.listeners += { JfxRuntime.run { mp?.volume = vol() } }
        Pulse.listeners += {
            JfxRuntime.run {
                val p = mp
                if (p != null) { attachSpectrum(p); if (!Pulse.enabled) ringClear() }
            }
        }
    }

    override fun load(file: File, autoPlay: Boolean) = loadInternal(file, autoPlay, 0L)

    override fun crossfadeTo(file: File, fadeMs: Long): Boolean {
        if (!available || !supports(file) || mp == null || !playing || fadeMs < 200L) return false
        loadInternal(file, true, fadeMs)
        return true
    }

    private fun loadInternal(file: File, autoPlay: Boolean, fadeMs: Long) = JfxRuntime.run {
        val old = mp
        val crossing = fadeMs > 0L && old != null && playing
        if (crossing) {
            // прежняя серия кроссфейда (если была) заканчивается сразу; текущий плеер уходит в затухание
            cancelFade()
            mp = null // его события после этого игнорируются
            playing = false
            ringClear()
        } else {
            disposeCurrent()
        }
        outFile = curFile
        curFile = file
        want = autoPlay
        if (autoPlay) measureStart() else askedAt = 0L
        anchor = -1L
        pos = 0L
        len = -1L
        pendingSeek = -1L
        try {
            val media = Media(file.toURI().toString())
            val p = MediaPlayer(media)
            p.volume = if (crossing) 0.0 else vol()
            applyEq(p)
            val refreshLen = Runnable {
                if (mp === p) {
                    val d = p.totalDuration
                    val ms = if (d == null || d.isUnknown || d.isIndefinite) -1L else d.toMillis().toLong()
                    // у mp3 без точного заголовка длительность уточняется по ходу чтения файла
                    if (ms > 0 || len <= 0) len = ms
                }
            }
            p.setOnReady {
                if (mp === p) p.volume = vol() // громкость задаётся ещё и по готовности: на старте она бывает не применена
                refreshLen.run()
                val want = pendingSeek
                if (mp === p && want >= 0L) {
                    pendingSeek = -1L
                    AppLog.logged("JfxEngine.loadInternal") { p.seek(Duration.millis(want.toDouble())) }
                }
            }
            p.totalDurationProperty().addListener(ChangeListener<Duration> { _, _, _ -> refreshLen.run() })
            p.currentTimeProperty().addListener(ChangeListener<Duration> { _, _, t ->
                if (mp === p && t != null) {
                    pos = t.toMillis().toLong()
                    posAtNs = System.nanoTime()
                    if (!clockSeen && playing && pos > 0) { clockSeen = true; mark("clock", pos) }
                }
            })
            attachSpectrum(p)
            p.setOnPlaying {
                if (mp === p) {
                    if (!want) { // пауза успела прийти раньше, чем плеер начал играть
                        AppLog.logged("JfxEngine.loadInternal #2") { p.pause() }
                        return@setOnPlaying
                    }
                    anchor = -1L
                    posAtNs = System.nanoTime()
                    playing = true
                    p.volume = vol()
                    mark("playing", pos)
                    listener?.onPlaying(this@JfxEngine)
                }
            }
            p.setOnPaused {
                if (mp === p) {
                    if (want) { // «играть» пришло раньше, чем плеер встал на паузу
                        restoreAnchor(p)
                        AppLog.logged("JfxEngine.loadInternal #3") { p.play() }
                        return@setOnPaused
                    }
                    playing = false
                    ringClear()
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
            if (crossing && old != null) startFade(old, fadeMs)
            if (autoPlay) p.play()
        } catch (_: Throwable) {
            if (crossing) {
                cancelFade()
                try { old?.stop(); old?.dispose() } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.loadInternal #4", loggedError) } // уходящий плеер не бросаем играть без хозяина
            }
            mp = null
            playing = false
            listener?.onError(this@JfxEngine)
        }
    }

    /** Кроссфейд: плавно меняем громкость старого и нового плееров по равномощной кривой. */
    private fun startFade(old: MediaPlayer, ms: Long) {
        val token = ++fadeToken
        fadeOut = old
        fadeInGain = 0.0
        val t0 = System.nanoTime()
        Thread({
            while (fadeToken == token) {
                val x = ((System.nanoTime() - t0) / 1_000_000.0 / ms).coerceIn(0.0, 1.0)
                val inG = Math.sin(x * Math.PI / 2)
                val outG = Math.cos(x * Math.PI / 2)
                JfxRuntime.run {
                    if (fadeToken == token) {
                        fadeInGain = inG
                        AppLog.logged("JfxEngine.startFade") { mp?.volume = vol() }
                        AppLog.logged("JfxEngine.startFade #2") { old.volume = volumeGain(volume) * outG * Loudness.gain(outFile) }
                    }
                }
                if (x >= 1.0) break
                try { Thread.sleep(40) } catch (_: InterruptedException) { break }
            }
            JfxRuntime.run { if (fadeToken == token) finishFade() }
        }, "jfx-crossfade").apply { isDaemon = true; start() }
    }

    /** Закрывает уходящий плеер, новый — на полную громкость. Только из потока JavaFX. */
    private fun finishFade() {
        fadeInGain = 1.0
        val o = fadeOut
        fadeOut = null
        AppLog.logged("JfxEngine.finishFade") { o?.stop(); o?.dispose() }
        AppLog.logged("JfxEngine.finishFade #2") { mp?.volume = vol() }
    }

    private fun cancelFade() {
        fadeToken++
        finishFade()
    }

    private fun disposeCurrent() {
        cancelFade()
        val p = mp
        mp = null // события старого плеера после этого игнорируются
        want = false
        playing = false
        ringClear()
        try {
            p?.stop()
            p?.dispose()
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.disposeCurrent", loggedError) }
    }

    /** Возвращает плеер на позицию, где поставили паузу (если она запомнена). */
    private fun restoreAnchor(p: MediaPlayer) {
        if (!anchorValid()) { anchor = -1L; return }
        val a = anchor
        AppLog.logged("JfxEngine.restoreAnchor") { p.seek(Duration.millis(a.toDouble())) }
        pos = a
    }

    override fun resume() {
        want = true
        JfxRuntime.run {
            val p = mp ?: return@run
            measureStart()
            restoreAnchor(p)
            p.play()
        }
    }

    override fun pause() {
        want = false
        JfxRuntime.run {
            if (fadeOut != null) cancelFade() // пауза посреди кроссфейда: уходящий трек обрывается
            val p = mp ?: return@run
            // запоминаем только первую паузу из серии: повторные нажатия не сдвигают позицию
            if (!anchorValid() && p.status == MediaPlayer.Status.PLAYING) {
                anchor = try { p.currentTime.toMillis().toLong() } catch (_: Throwable) { pos }
                anchorAt = System.nanoTime()
            } else if (anchorValid()) {
                anchorAt = System.nanoTime() // серия продолжается — позиция остаётся прежней
            }
            p.pause()
        }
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
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in JfxEngine.stopBlocking", loggedError) }
    }

    override fun seek(ms: Long) {
        pos = ms
        posAtNs = System.nanoTime()
        ringClear()
        if (anchorValid()) { anchor = ms; anchorAt = System.nanoTime() } // перемотка в паузе — возобновляем уже с новой позиции
        JfxRuntime.run {
            if (fadeOut != null) cancelFade()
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
        JfxRuntime.run { mp?.volume = vol() }
    }

    override fun release() = JfxRuntime.run { disposeCurrent() }

    companion object {
        private val EXT = setOf("mp3", "m4a", "aac", "wav", "aif", "aiff")
        private const val RING = 128 // 128 × 20 мс ≈ 2,5 с спектра

        /**
         * Подгонка пульса под слышимый звук, мс. Положительное — вспышка позже, отрицательное — раньше.
         * 0 = ровно по часам медиа (так же считается позиция трека). Если на конкретной системе звук идёт
         * с заметной задержкой выхода (Bluetooth и т. п.), здесь единственное место, которое надо подкрутить.
         */
        const val PULSE_OFFSET_MS = 0L
    }
}
