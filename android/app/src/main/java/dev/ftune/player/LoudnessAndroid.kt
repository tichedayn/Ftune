package dev.ftune.player

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.log10

private const val BOOSTED_DB = 5f // столько добавляет SoundEffects тихим webm/opus

/**
 * Громкость файла системным декодером, без FFmpeg: средний RMS блоков по ~0,4 с, тихие места (ниже −50 дБ)
 * не считаются. Возвращает дБ относительно полной шкалы с учётом усиления webm/opus.
 */
fun measureLoudness(file: File): Float? {
    val ex = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        ex.setDataSource(file.absolutePath)
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        val format = ex.getTrackFormat(track)
        ex.selectTrack(track)
        val block = (format.getInteger(MediaFormat.KEY_SAMPLE_RATE) *
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * 0.4).toInt()
        val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = c
        c.configure(format, null, null, 0)
        c.start()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var sum = 0.0
        var n = 0
        var total = 0.0
        var blocks = 0
        var idle = 0
        while (idle < 500) {
            if (!inputDone) {
                val i = c.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val size = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (size < 0) {
                        c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val o = c.dequeueOutputBuffer(info, 5000)
            if (o < 0) { idle++; continue }
            idle = 0
            val buf = c.getOutputBuffer(o)!!
            buf.position(info.offset)
            buf.limit(info.offset + info.size)
            val pcm = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
            while (pcm.hasRemaining()) {
                val s = pcm.get() / 32768.0
                sum += s * s
                if (++n >= block) {
                    val power = sum / n
                    if (power > 1e-5) { total += power; blocks++ }
                    sum = 0.0
                    n = 0
                }
            }
            c.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (blocks == 0) return null
        val quiet = file.extension.lowercase().let { it == "webm" || it == "opus" }
        return (10 * log10(total / blocks)).toFloat() + if (quiet) BOOSTED_DB else 0f
    } finally {
        AppLog.logged("Loudness.release") { codec?.release() }
        ex.release()
    }
}
