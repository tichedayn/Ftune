package dev.ftune.player

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Чинит длительность у «фрагментированных» m4a, которые получаются при скачивании HLS-потоков.
 * У таких файлов в заголовке (mvhd/mdhd) стоит длительность первого фрагмента (около 10 секунд) или ноль,
 * хотя играют они целиком. Здесь настоящая длительность считается по всем фрагментам (moof/trun),
 * после чего в заголовке исправляются только поля длительности (размер файла не меняется).
 */
object Mp4Duration {
    private val checked = ConcurrentHashMap<String, Long>()

    private fun stampOf(f: File): Long = f.length() * 31 + f.lastModified()

    /** true — заголовок был исправлен. Безопасно вызывать много раз: проверенный файл повторно не читается. */
    fun repair(file: File): Boolean {
        val ext = file.extension.lowercase()
        if (ext != "m4a" && ext != "mp4") return false
        val key = file.absolutePath
        if (checked[key] == stampOf(file)) return false
        val fixed = try {
            // склеенный из кусков файл переписываем целиком; если не вышло — чиним хотя бы длительность
            Mp4Defrag.defragment(file) || doRepair(file)
        } catch (_: Throwable) {
            false
        }
        checked[key] = stampOf(file)
        return fixed
    }

    private class Box(val type: String, val start: Long, val size: Long, val hdr: Int) {
        val payload: Long get() = start + hdr
        val end: Long get() = start + size
    }

    private fun readBox(raf: RandomAccessFile, pos: Long, end: Long): Box? {
        if (pos + 8 > end) return null
        raf.seek(pos)
        val h = ByteArray(16)
        if (raf.read(h, 0, 8) < 8) return null
        var size = ByteBuffer.wrap(h, 0, 4).int.toLong() and 0xFFFFFFFFL
        val type = String(h, 4, 4, Charsets.ISO_8859_1)
        var hdr = 8
        if (size == 1L) {
            if (raf.read(h, 8, 8) < 8) return null
            size = ByteBuffer.wrap(h, 8, 8).long
            hdr = 16
        } else if (size == 0L) {
            size = end - pos
        }
        if (size < hdr) return null
        if (pos + size > end) size = end - pos // обрезанный хвост файла
        return Box(type, pos, size, hdr)
    }

    private fun children(raf: RandomAccessFile, parent: Box?, fileLen: Long): List<Box> {
        val out = ArrayList<Box>()
        var pos = parent?.payload ?: 0L
        val end = parent?.end ?: fileLen
        while (true) {
            val b = readBox(raf, pos, end) ?: break
            out += b
            pos = b.end
            if (out.size > 200_000) break
        }
        return out
    }

    private fun bytesOf(raf: RandomAccessFile, off: Long, n: Int): ByteArray {
        val b = ByteArray(n)
        raf.seek(off)
        raf.readFully(b)
        return b
    }

    private fun u32(b: ByteArray, i: Int): Long = ByteBuffer.wrap(b, i, 4).int.toLong() and 0xFFFFFFFFL
    private fun u64(b: ByteArray, i: Int): Long = ByteBuffer.wrap(b, i, 8).long

    /** Поле длительности: смещение от начала payload и размер (4 или 8 байт). */
    private class Field(val off: Long, val wide: Boolean, val timescale: Long, val value: Long)

    /** mvhd / mdhd: version/flags, ctime, mtime, timescale, duration. */
    private fun timeHeader(raf: RandomAccessFile, b: Box): Field {
        val v = bytesOf(raf, b.payload, 1)[0].toInt()
        return if (v == 1) {
            val d = bytesOf(raf, b.payload, 32)
            Field(b.payload + 24, true, u32(d, 20), u64(d, 24))
        } else {
            val d = bytesOf(raf, b.payload, 20)
            Field(b.payload + 16, false, u32(d, 12), u32(d, 16))
        }
    }

    private fun doRepair(file: File): Boolean {
        val patches = ArrayList<Triple<Long, Boolean, Long>>() // смещение, 8 байт?, значение
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val top = children(raf, null, len)
            val moov = top.firstOrNull { it.type == "moov" } ?: return false
            val moofs = top.filter { it.type == "moof" }
            if (moofs.isEmpty()) return false // обычный (не фрагментированный) файл — заголовок верный

            val mk = children(raf, moov, len)
            val mvhd = mk.firstOrNull { it.type == "mvhd" } ?: return false
            val trak = mk.firstOrNull { it.type == "trak" } ?: return false
            val tk = children(raf, trak, len)
            val tkhd = tk.firstOrNull { it.type == "tkhd" }
            val mdia = tk.firstOrNull { it.type == "mdia" } ?: return false
            val mdhd = children(raf, mdia, len).firstOrNull { it.type == "mdhd" } ?: return false

            val mv = timeHeader(raf, mvhd)
            val md = timeHeader(raf, mdhd)
            if (mv.timescale <= 0 || md.timescale <= 0) return false

            // номер дорожки и длительность сэмпла «по умолчанию» из moov/mvex/trex
            var trackId = 1L
            if (tkhd != null) {
                val v = bytesOf(raf, tkhd.payload, 1)[0].toInt()
                val d = bytesOf(raf, tkhd.payload, 24)
                trackId = if (v == 1) u32(bytesOf(raf, tkhd.payload, 24), 20) else u32(d, 12)
            }
            var trexDur = 0L
            var mehd: Box? = null
            val mvex = mk.firstOrNull { it.type == "mvex" }
            if (mvex != null) {
                for (c in children(raf, mvex, len)) {
                    if (c.type == "trex") {
                        val d = bytesOf(raf, c.payload, 20)
                        if (u32(d, 4) == trackId) trexDur = u32(d, 12)
                    } else if (c.type == "mehd") {
                        mehd = c
                    }
                }
            }

            var total = 0L
            for (moof in moofs) {
                if (moof.size > 16L * 1024 * 1024) return false
                val buf = bytesOf(raf, moof.start, moof.size.toInt())
                total += moofDuration(buf, moof.hdr, buf.size, trackId, trexDur)
            }
            if (total <= 0L) return false

            // уже верно (с запасом 1 секунда)? тогда не трогаем
            val have = md.value.toDouble() / md.timescale
            val real = total.toDouble() / md.timescale
            if (Math.abs(have - real) < 1.0) return false

            val movieTicks = total * mv.timescale / md.timescale
            if (!md.wide && total > 0xFFFFFFFFL) return false
            if (!mv.wide && movieTicks > 0xFFFFFFFFL) return false
            patches += Triple(md.off, md.wide, total)
            patches += Triple(mv.off, mv.wide, movieTicks)
            if (tkhd != null) {
                val v = bytesOf(raf, tkhd.payload, 1)[0].toInt()
                if (v == 1) patches += Triple(tkhd.payload + 28, true, movieTicks)
                else if (movieTicks <= 0xFFFFFFFFL) patches += Triple(tkhd.payload + 20, false, movieTicks)
            }
            if (mehd != null) {
                val v = bytesOf(raf, mehd.payload, 1)[0].toInt()
                if (v == 1) patches += Triple(mehd.payload + 4, true, movieTicks)
                else if (movieTicks <= 0xFFFFFFFFL) patches += Triple(mehd.payload + 4, false, movieTicks)
            }
        }
        if (patches.isEmpty()) return false
        RandomAccessFile(file, "rw").use { raf ->
            for ((off, wide, value) in patches) {
                raf.seek(off)
                if (wide) raf.write(ByteBuffer.allocate(8).putLong(value).array())
                else raf.write(ByteBuffer.allocate(4).putInt(value.toInt()).array())
            }
        }
        return true
    }

    /** Сумма длительностей сэмплов нужной дорожки внутри одного moof (в единицах mdhd.timescale). */
    private fun moofDuration(b: ByteArray, from: Int, to: Int, trackId: Long, trexDur: Long): Long {
        var sum = 0L
        var p = from
        while (p + 8 <= to) {
            val size = u32(b, p).toInt()
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || p + size > to) break
            if (type == "traf") sum += trafDuration(b, p + 8, p + size, trackId, trexDur)
            p += size
        }
        return sum
    }

    private fun trafDuration(b: ByteArray, from: Int, to: Int, trackId: Long, trexDur: Long): Long {
        var defDur = trexDur
        var matches = true
        var sum = 0L
        var p = from
        while (p + 8 <= to) {
            val size = u32(b, p).toInt()
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || p + size > to) break
            val q = p + 8
            when (type) {
                "tfhd" -> {
                    val flags = (u32(b, q) and 0xFFFFFFL).toInt()
                    matches = u32(b, q + 4) == trackId
                    var i = q + 8
                    if (flags and 0x1 != 0) i += 8
                    if (flags and 0x2 != 0) i += 4
                    if (flags and 0x8 != 0) defDur = u32(b, i)
                }
                "trun" -> if (matches) {
                    val flags = (u32(b, q) and 0xFFFFFFL).toInt()
                    val count = u32(b, q + 4)
                    var i = q + 8
                    if (flags and 0x1 != 0) i += 4
                    if (flags and 0x4 != 0) i += 4
                    if (flags and 0x100 != 0) {
                        for (s in 0 until count) {
                            sum += u32(b, i)
                            i += 4
                            if (flags and 0x200 != 0) i += 4
                            if (flags and 0x400 != 0) i += 4
                            if (flags and 0x800 != 0) i += 4
                        }
                    } else {
                        sum += count * defDur
                    }
                }
            }
            p += size
        }
        return sum
    }
}
