package dev.ftune.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Уровни баса и голоса прямо из звука плеера (без разрешения на микрофон). Звук проходит здесь раньше,
 * чем слышен, поэтому каждому кусочку назначается время, когда он прозвучит.
 */
object PulseTap : TeeAudioProcessor.AudioBufferSink {
    private class Level(val at: Long, val bass: Float, val voice: Float)
    private val queue = ArrayDeque<Level>()
    private var rate = 44100
    private var channels = 2
    private var pcm16 = true
    private var playAt = 0L
    private var bassLp = 0f
    private var low = 0f
    private var band = 0f
    private var last = Level(0L, 0f, 0f)

    @Synchronized
    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz
        channels = channelCount
        pcm16 = encoding == C.ENCODING_PCM_16BIT
        queue.clear()
        playAt = 0L
    }

    @Synchronized
    override fun handleBuffer(buffer: ByteBuffer) {
        if (!Pulse.enabled || !pcm16 || rate <= 0 || channels <= 0) return
        val pcm = buffer.asReadOnlyBuffer().order(ByteOrder.nativeOrder()).asShortBuffer()
        val frames = pcm.remaining() / channels
        val chunk = rate / 100 // 10 мс
        val kBass = (1 - exp(-2 * PI * 150 / rate)).toFloat()
        val kLow = (1 - exp(-2 * PI * 300 / rate)).toFloat()
        val kHigh = (1 - exp(-2 * PI * 3000 / rate)).toFloat()
        var start = 0
        while (start < frames) {
            val end = minOf(start + chunk, frames)
            var b = 0f
            var v = 0f
            for (frame in start until end) {
                var x = 0f
                for (c in 0 until channels) x += pcm.get(frame * channels + c) / 32768f
                x /= channels
                bassLp += (x - bassLp) * kBass
                low += (x - low) * kLow
                band += (x - low - band) * kHigh
                b += bassLp * bassLp
                v += band * band
            }
            val n = end - start
            playAt = maxOf(playAt, System.nanoTime())
            queue.addLast(Level(playAt, sqrt(b / n), sqrt(v / n)))
            playAt += n * 1_000_000_000L / rate
            start = end
        }
        while (queue.size > 600) queue.removeFirst()
    }

    /** Уровни того, что звучит сейчас: бас и голос. */
    @Synchronized
    fun now(): Pair<Float, Float> {
        val t = System.nanoTime()
        while (queue.isNotEmpty() && queue.first().at <= t) last = queue.removeFirst()
        return if (t - last.at > 200_000_000L) 0f to 0f else last.bass to last.voice
    }
}

/** Обычные декодеры ExoPlayer, но с «отводом» звука для пульса. */
class PulseRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setAudioProcessors(arrayOf(TeeAudioProcessor(PulseTap)))
            .build()
}
