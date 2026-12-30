package dev.ftune.player

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

private const val STEP_MS = 30

/** Вступления вокала всего трека. Считается один раз в фоне, пока открыт текст. */
@Composable
internal fun rememberVocals(file: File?): VocalAligner {
    var vocals by remember(file) { mutableStateOf(VocalAligner()) }
    LaunchedEffect(file) {
        if (file != null) vocals = withContext(Dispatchers.Default) {
            val levels = runCatching { decodeVoice(file) { isActive } }.getOrDefault(FloatArray(0))
            scanVocals { levels.getOrElse((it / STEP_MS).toInt()) { 0f } }
        }
    }
    return vocals
}

private fun decodeVoice(file: File, active: () -> Boolean): FloatArray {
    val bins = 20 * 60 * 1000 / STEP_MS
    val sum = FloatArray(bins)
    val count = IntArray(bins)
    var last = 0
    val source = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        source.setDataSource(file.path)
        val index = (0 until source.trackCount).first {
            source.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
        }
        val format = source.getTrackFormat(index)
        source.selectTrack(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var fed = false
        var low = 0f // всё ниже ~300 Гц
        var band = 0f // затем всё ниже ~3 кГц
        while (active()) {
            if (!fed) {
                val i = decoder.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val size = source.readSampleData(decoder.getInputBuffer(i)!!, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        fed = true
                    } else {
                        decoder.queueInputBuffer(i, 0, size, source.sampleTime, 0)
                        source.advance()
                    }
                }
            }
            val o = decoder.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else if (o >= 0) {
                val bytes = decoder.getOutputBuffer(o)!!
                bytes.position(info.offset)
                bytes.limit(info.offset + info.size)
                val pcm = bytes.order(ByteOrder.nativeOrder()).asShortBuffer()
                val kLow = (1 - exp(-2 * PI * 300 / rate)).toFloat()
                val kHigh = (1 - exp(-2 * PI * 3000 / rate)).toFloat()
                for (frame in 0 until pcm.remaining() / channels) {
                    var x = 0f
                    for (c in 0 until channels) x += pcm.get(frame * channels + c) / 32768f
                    x /= channels
                    low += (x - low) * kLow
                    band += (x - low - band) * kHigh
                    val bin = ((info.presentationTimeUs / 1000 + frame * 1000L / rate) / STEP_MS).toInt()
                    if (bin in 0 until bins) {
                        sum[bin] += band * band
                        count[bin]++
                        last = max(last, bin)
                    }
                }
                decoder.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
    } finally {
        codec?.release()
        source.release()
    }
    return FloatArray(last + 1) { if (count[it] > 0) sqrt(sum[it] / count[it]) else 0f }
}

/** Огибающая голоса 0..1: фон инструментов уходит в нижнюю границу. */
internal class VoiceFollower {
    private var lastNs = 0L
    private var smooth = 0f
    private var floor = Float.MAX_VALUE
    private var top = 0f
    private var shown = 0f

    fun update(level: Float, nowNs: Long): Float {
        val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1e9f).coerceIn(0.001f, 0.1f)
        lastNs = nowNs
        fun follow(tau: Float) = 1f - exp(-dt / tau)
        smooth += (level - smooth) * follow(if (level > smooth) 0.02f else 0.06f)
        floor = if (smooth < floor) smooth else floor + (smooth - floor) * follow(2.5f)
        top = max(smooth, top * exp(-dt / 6f))
        val range = max(top - floor, max(top * 0.35f, 0.006f))
        val x = ((smooth - floor) / range).coerceIn(0f, 1f)
        shown += (x * x - shown) * follow(if (x * x > shown) 0.025f else 0.11f)
        return shown.coerceIn(0f, 1f)
    }
}
