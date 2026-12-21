package dev.ftune.player

import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * flac, ogg (vorbis) через javax.sound + вшитые декодеры (jflac, vorbisspi).
 * Перемотка: поток открывается заново и пропускает нужное число сэмплов.
 */
class JavaSoundEngine : AudioEngine {
    override val name = "JavaSound"
    override val available: Boolean = true
    override var listener: EngineListener? = null

    @Volatile private var session: Session? = null
    @Volatile private var playing = false
    @Volatile private var volume = DEFAULT_VOLUME
    @Volatile private var len = -1L

    override fun supports(file: File) = file.extension.lowercase() in EXT

    override val isPlaying: Boolean get() = playing
    override val length: Long get() = len
    /** Бас того места, которое слышно прямо сейчас (а не того, что только декодируется). */
    override val level: Float get() = session?.takeIf { !it.paused }?.heardLevel() ?: 0f
    override val voice: Float get() = session?.takeIf { !it.paused }?.heardLevel(voice = true) ?: 0f
    override val position: Long
        get() {
            val s = session ?: return 0L
            val l = s.line ?: return s.startMs
            return s.startMs + l.microsecondPosition / 1000
        }

    private inner class Session(val file: File, val startMs: Long, startPaused: Boolean) : Thread("js-audio") {
        @Volatile var cancelled = false
        @Volatile var paused = startPaused
        @Volatile var line: SourceDataLine? = null

        init { isDaemon = true }

        // уровень баса по окнам в 10 мс; кольцо на ~5 с с запасом перекрывает буфер вывода
        private val levels = FloatArray(512)
        @Volatile private var windowFrames = 0
        private var frames = 0L
        private var low = 0f
        private var low2 = 0f
        private var sum = 0.0
        private val voiceLevels = FloatArray(512)
        private var bottom = 0f
        private var mid = 0f
        private var midSum = 0.0

        fun heardLevel(voice: Boolean = false): Float {
            val l = line ?: return 0f
            val w = windowFrames
            if (w == 0) return 0f
            val frame = (l.microsecondPosition / 1e6 * l.format.sampleRate).toLong()
            return (if (voice) voiceLevels else levels)[((frame / w) % levels.size).toInt()]
        }

        private fun analyze(buf: ByteArray, n: Int, fmt: AudioFormat) {
            val w = (fmt.sampleRate / 100).toInt().coerceAtLeast(1)
            windowFrames = w
            // два однополюсных фильтра подряд (≈ -12 дБ/окт.) на 110 Гц: остаются бочка и бас, голос и тарелки отрезаны
            val a = (1.0 - kotlin.math.exp(-2.0 * Math.PI * 110.0 / fmt.sampleRate)).toFloat()
            // средние для пульса по вокалу: всё ниже 300 Гц вычитается, выше 3,4 кГц сглаживается
            val aLo = (1.0 - kotlin.math.exp(-2.0 * Math.PI * 300.0 / fmt.sampleRate)).toFloat()
            val aHi = (1.0 - kotlin.math.exp(-2.0 * Math.PI * 3400.0 / fmt.sampleRate)).toFloat()
            var i = 0
            while (i + 1 < n) {
                val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort() / 32768f
                bottom += aLo * (s - bottom)
                mid += aHi * ((s - bottom) - mid)
                midSum += (mid * mid).toDouble()
                low += a * (s - low)
                low2 += a * (low - low2)
                sum += (low2 * low2).toDouble()
                frames++
                if (frames % w == 0L) {
                    levels[(((frames - 1) / w) % levels.size).toInt()] = kotlin.math.sqrt(sum / w).toFloat()
                    sum = 0.0
                    voiceLevels[(((frames - 1) / w) % levels.size).toInt()] = kotlin.math.sqrt(midSum / w).toFloat()
                    midSum = 0.0
                }
                i += fmt.frameSize
            }
        }

        override fun run() {
            var raw: AudioInputStream? = null
            var pcm: AudioInputStream? = null
            var l: SourceDataLine? = null
            try {
                raw = AudioSystem.getAudioInputStream(file)
                val src = raw.format
                val fmt = AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED, src.sampleRate, 16,
                    src.channels, src.channels * 2, src.sampleRate, false
                )
                pcm = if (src.encoding == fmt.encoding && src.sampleSizeInBits == 16 && !src.isBigEndian)
                    raw else AudioSystem.getAudioInputStream(fmt, raw)

                l = AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, fmt)) as SourceDataLine
                l.open(fmt, fmt.frameSize * (fmt.sampleRate.toInt() / 4).coerceAtLeast(4096))
                line = l

                if (startMs > 0) {
                    var toSkip = (startMs * fmt.sampleRate.toDouble() / 1000.0).toLong() * fmt.frameSize
                    val tmp = ByteArray(65536)
                    while (toSkip > 0 && !cancelled) {
                        val n = pcm.read(tmp, 0, minOf(tmp.size.toLong(), toSkip).toInt())
                        if (n < 0) break
                        toSkip -= n
                    }
                }

                val eq = BiquadEq(fmt.sampleRate, fmt.channels)
                val buf = ByteArray(fmt.frameSize * 4096)
                var eof = false
                while (!cancelled && !eof) {
                    var n = pcm.read(buf, 0, buf.size)
                    if (n < 0) { eof = true; break }
                    n -= n % fmt.frameSize
                    eq.process(buf, n)
                    analyze(buf, n, fmt)
                    applyVolume(buf, n, file)
                    var off = 0
                    while (off < n && !cancelled) {
                        if (paused) { sleep(30); continue }
                        if (!l.isRunning) l.start()
                        off += l.write(buf, off, n - off) // при l.stop() возвращается раньше
                    }
                }
                if (!cancelled) {
                    // доигрываем остаток буфера
                    while (paused && !cancelled) sleep(30)
                    if (!cancelled) {
                        if (!l.isRunning) l.start()
                        l.drain()
                    }
                }
                if (!cancelled && session === this) {
                    playing = false
                    listener?.onFinished(this@JavaSoundEngine)
                }
            } catch (_: Throwable) {
                if (!cancelled && session === this) {
                    playing = false
                    listener?.onError(this@JavaSoundEngine)
                }
            } finally {
                AppLog.logged("JavaSoundEngine.run") { l?.stop(); l?.flush(); l?.close() }
                AppLog.logged("JavaSoundEngine.run #2") { pcm?.close() }
                AppLog.logged("JavaSoundEngine.run #3") { raw?.close() }
            }
        }
    }

    /** 16-бит little-endian PCM: умножаем сэмплы на громкость. */
    private fun applyVolume(buf: ByteArray, n: Int, file: File) {
        val g = volumeGain(volume).toFloat() * Loudness.gain(file)
        if (g >= 1f) return
        var i = 0
        while (i + 1 < n) {
            val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            val o = (s * g).toInt().coerceIn(-32768, 32767)
            buf[i] = o.toByte()
            buf[i + 1] = (o shr 8).toByte()
            i += 2
        }
    }

    private fun probeLength(f: File): Long = try {
        val aff = AudioSystem.getAudioFileFormat(f)
        val micros = (aff.properties()["duration"] as? Number)?.toLong() ?: 0L
        when {
            micros > 0 -> micros / 1000
            aff.frameLength > 0 && aff.format.frameRate > 0 ->
                (aff.frameLength * 1000.0 / aff.format.frameRate).toLong()
            else -> -1L
        }
    } catch (_: Throwable) {
        -1L
    }

    private fun cancelSession() {
        val old = session
        session = null
        if (old != null) {
            old.cancelled = true
            AppLog.logged("JavaSoundEngine.cancelSession") { old.line?.stop(); old.line?.flush() }
        }
    }

    override fun load(file: File, autoPlay: Boolean) {
        cancelSession()
        len = probeLength(file)
        val s = Session(file, 0L, !autoPlay)
        session = s
        playing = autoPlay
        s.start()
        if (autoPlay) listener?.onPlaying(this)
    }

    override fun resume() {
        val s = session ?: return
        if (!s.paused) return
        s.paused = false
        playing = true
        listener?.onPlaying(this)
    }

    override fun pause() {
        val s = session ?: return
        s.paused = true
        AppLog.logged("JavaSoundEngine.pause") { s.line?.stop() }
        if (playing) {
            playing = false
            listener?.onPaused(this)
        }
    }

    override fun stop() {
        cancelSession()
        playing = false
    }

    override fun stopBlocking() {
        val old = session
        stop()
        AppLog.logged("JavaSoundEngine.stopBlocking") { old?.join(2000) }
    }

    override fun seek(ms: Long) {
        val old = session ?: return
        val wasPaused = old.paused
        cancelSession()
        val s = Session(old.file, ms.coerceAtLeast(0L), wasPaused)
        session = s
        s.start()
    }

    override fun setVolume(v: Int) {
        volume = v.coerceIn(0, 100)
    }

    override fun release() = stop()

    companion object {
        private val EXT = setOf("flac", "ogg", "oga")
    }
}
