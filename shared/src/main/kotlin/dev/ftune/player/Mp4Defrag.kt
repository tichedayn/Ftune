package dev.ftune.player

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Превращает «фрагментированный» m4a (склеенный HLS-поток, так приходит SoundCloud) в обычный:
 * с таблицей сэмплов, по которой плеер точно перематывает. Звук не перекодируется.
 */
object Mp4Defrag {
    private class Box(val type: String, val start: Long, val size: Long, val hdr: Int)
    private class Run(val offset: Long, val sizes: IntArray, val durations: LongArray)

    private fun ByteBuffer.u32(i: Int): Long = getInt(i).toLong() and 0xFFFFFFFFL

    private fun boxes(f: RandomAccessFile, from: Long, to: Long): List<Box> {
        val out = ArrayList<Box>()
        var p = from
        while (p + 8 <= to) {
            f.seek(p)
            var size = f.readInt().toLong() and 0xFFFFFFFFL
            val type = String(ByteArray(4).also { f.readFully(it) }, Charsets.ISO_8859_1)
            var hdr = 8
            if (size == 1L) {
                size = f.readLong()
                hdr = 16
            } else if (size == 0L) size = to - p
            if (size < hdr || p + size > to) break
            out += Box(type, p, size, hdr)
            p += size
        }
        return out
    }

    private fun bytes(f: RandomAccessFile, b: Box): ByteArray {
        require(b.size < 32L * 1024 * 1024)
        return ByteArray(b.size.toInt()).also { f.seek(b.start); f.readFully(it) }
    }

    private fun box(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(payload.size + 8).putInt(payload.size + 8)
            .put(type.toByteArray(Charsets.ISO_8859_1)).put(payload).array()

    private fun table(type: String, write: DataOutputStream.() -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply { writeInt(0); write() }
        return box(type, bytes.toByteArray())
    }

    /** true — файл переписан. Обычные и непонятные файлы не трогает. */
    fun defragment(file: File): Boolean {
        val tmp = File(file.path + ".defrag")
        return try {
            rewrite(file, tmp) && replace(tmp, file)
        } catch (_: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }

    private fun replace(tmp: File, file: File): Boolean {
        val time = file.lastModified()
        // Windows не переименовывает поверх существующего файла
        val old = File(file.path + ".old")
        old.delete()
        if (!file.renameTo(old)) return false
        if (!tmp.renameTo(file)) {
            old.renameTo(file)
            return false
        }
        old.delete()
        // дата нужна для сортировки библиотеки
        file.setLastModified(time)
        return true
    }

    private fun rewrite(source: File, target: File): Boolean = RandomAccessFile(source, "r").use { f ->
        val top = boxes(f, 0, f.length())
        val moofs = top.filter { it.type == "moof" }
        val moov = top.firstOrNull { it.type == "moov" } ?: return false
        if (moofs.isEmpty()) return false
        val children = boxes(f, moov.start + moov.hdr, moov.start + moov.size)
        if (children.count { it.type == "trak" } != 1) return false

        // значения по умолчанию из moov/mvex/trex
        var defDuration = 0L
        var defSize = 0L
        children.firstOrNull { it.type == "mvex" }?.let { mvex ->
            boxes(f, mvex.start + mvex.hdr, mvex.start + mvex.size).firstOrNull { it.type == "trex" }?.let {
                val b = ByteBuffer.wrap(bytes(f, it))
                defDuration = b.u32(20)
                defSize = b.u32(24)
            }
        }

        val runs = ArrayList<Run>()
        for (moof in moofs) {
            for (traf in boxes(f, moof.start + moof.hdr, moof.start + moof.size).filter { it.type == "traf" }) {
                var base = moof.start
                var next = base
                var duration = defDuration
                var size = defSize
                for (child in boxes(f, traf.start + traf.hdr, traf.start + traf.size)) {
                    if (child.type != "tfhd" && child.type != "trun") continue
                    val b = ByteBuffer.wrap(bytes(f, child))
                    val flags = b.getInt(8) and 0xFFFFFF
                    if (child.type == "tfhd") {
                        var i = 16
                        if (flags and 0x1 != 0) { base = b.getLong(i); next = base; i += 8 }
                        if (flags and 0x2 != 0) i += 4
                        if (flags and 0x8 != 0) { duration = b.u32(i); i += 4 }
                        if (flags and 0x10 != 0) size = b.u32(i)
                    } else {
                        val count = b.getInt(12)
                        require(count in 0..1_000_000)
                        var i = 16
                        var offset = next
                        if (flags and 0x1 != 0) { offset = base + b.getInt(i); i += 4 }
                        if (flags and 0x4 != 0) i += 4
                        val sizes = IntArray(count)
                        val durations = LongArray(count)
                        for (s in 0 until count) {
                            durations[s] = if (flags and 0x100 != 0) b.u32(i).also { i += 4 } else duration
                            sizes[s] = (if (flags and 0x200 != 0) b.u32(i).also { i += 4 } else size).toInt()
                            if (flags and 0x400 != 0) i += 4
                            if (flags and 0x800 != 0) { if (b.getInt(i) != 0) return false; i += 4 }
                            require(sizes[s] > 0 && durations[s] > 0)
                        }
                        val length = sizes.fold(0L) { a, n -> a + n }
                        // обрезанный файл не переписываем
                        require(offset >= 0 && offset + length <= f.length())
                        next = offset + length
                        if (count > 0) runs += Run(offset, sizes, durations)
                    }
                }
            }
        }
        if (runs.isEmpty()) return false

        val total = runs.sumOf { r -> r.durations.sum() }
        val data = runs.sumOf { r -> r.sizes.fold(0L) { a, n -> a + n } }
        val ftyp = top.firstOrNull { it.type == "ftyp" }?.let { bytes(f, it) } ?: return false
        require(data < 0xF0000000L)

        fun scale(header: ByteArray): Long = ByteBuffer.wrap(header).u32(if (header[8].toInt() == 1) 28 else 20)
        fun find(parent: Box, type: String) = boxes(f, parent.start + parent.hdr, parent.start + parent.size).first { it.type == type }
        val trak = children.first { it.type == "trak" }
        val mediaScale = scale(bytes(f, find(find(trak, "mdia"), "mdhd")))
        val movieScale = scale(bytes(f, children.first { it.type == "mvhd" }))
        require(mediaScale > 0 && movieScale > 0)
        val movieTotal = total * movieScale / mediaScale

        fun patched(header: ByteArray, at0: Int, at1: Int, value: Long): ByteArray {
            val b = ByteBuffer.wrap(header)
            if (header[8].toInt() == 1) b.putLong(at1, value) else b.putInt(at0, value.toInt())
            return header
        }

        fun buildMoov(dataStart: Long): ByteArray {
            fun rebuild(b: Box): ByteArray = when (b.type) {
                "mvex", "edts" -> ByteArray(0)
                "mvhd" -> patched(bytes(f, b), 24, 32, movieTotal)
                "tkhd" -> patched(bytes(f, b), 28, 36, movieTotal)
                "mdhd" -> patched(bytes(f, b), 24, 32, total)
                "moov", "trak", "mdia", "minf" -> {
                    val out = ByteArrayOutputStream()
                    boxes(f, b.start + b.hdr, b.start + b.size).forEach { out.write(rebuild(it)) }
                    box(b.type, out.toByteArray())
                }
                "stbl" -> {
                    val out = ByteArrayOutputStream()
                    out.write(bytes(f, find(b, "stsd")))
                    // одинаковые длительности подряд — одной записью
                    val times = ArrayList<LongArray>()
                    runs.forEach { r ->
                        r.durations.forEach { d ->
                            if (times.lastOrNull()?.get(1) == d) times.last()[0]++ else times.add(longArrayOf(1, d))
                        }
                    }
                    out.write(table("stts") {
                        writeInt(times.size)
                        times.forEach { writeInt(it[0].toInt()); writeInt(it[1].toInt()) }
                    })
                    val chunks = runs.indices.filter { it == 0 || runs[it].sizes.size != runs[it - 1].sizes.size }
                    out.write(table("stsc") {
                        writeInt(chunks.size)
                        chunks.forEach { writeInt(it + 1); writeInt(runs[it].sizes.size); writeInt(1) }
                    })
                    out.write(table("stsz") {
                        writeInt(0)
                        writeInt(runs.sumOf { it.sizes.size })
                        runs.forEach { r -> r.sizes.forEach { writeInt(it) } }
                    })
                    out.write(table("stco") {
                        writeInt(runs.size)
                        var at = dataStart
                        runs.forEach { r -> writeInt(at.toInt()); at += r.sizes.fold(0L) { a, n -> a + n } }
                    })
                    box("stbl", out.toByteArray())
                }
                else -> bytes(f, b)
            }
            return rebuild(moov)
        }

        val dataStart = ftyp.size + buildMoov(0).size + 8L
        target.outputStream().buffered().use { out ->
            out.write(ftyp)
            out.write(buildMoov(dataStart))
            out.write(ByteBuffer.allocate(8).putInt((data + 8).toInt()).put("mdat".toByteArray()).array())
            val buffer = ByteArray(1 shl 16)
            for (run in runs) {
                f.seek(run.offset)
                var left = run.sizes.fold(0L) { a, n -> a + n }
                while (left > 0) {
                    val n = minOf(left, buffer.size.toLong()).toInt()
                    f.readFully(buffer, 0, n)
                    out.write(buffer, 0, n)
                    left -= n
                }
            }
        }
        true
    }
}
