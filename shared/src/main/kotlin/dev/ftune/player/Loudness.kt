package dev.ftune.player

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.math.pow

/**
 * Нормализация громкости: у каждого трека один раз меряется громкость, и плеер приглушает те, что громче [TARGET_DB].
 * Тихие треки не усиливаются (плееры умеют только убавлять). Замер даёт платформа ([analyzer]), он идёт в фоне,
 * поэтому у нового трека уровень выставляется через несколько секунд после старта.
 */
object Loudness {
    const val TARGET_DB = -16f

    /** Громкость файла в дБ (LUFS на ПК, RMS на Android) или null, если измерить не удалось. */
    @Volatile var analyzer: ((File) -> Float?)? = null
    /** Замер готов: движкам пора заново выставить громкость. */
    val listeners = CopyOnWriteArrayList<() -> Unit>()

    private val cache = ConcurrentHashMap<String, Float>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newFixedThreadPool(2) { r -> Thread(r, "loudness").apply { isDaemon = true } }
    @Volatile private var cacheFile: File? = null

    /** Где хранить замеры между запусками. */
    fun attachCache(file: File) {
        cacheFile = file
        AppLog.logged("Loudness.attachCache") {
            if (file.exists()) file.forEachLine { line ->
                val db = line.substringAfterLast('\t').toFloatOrNull()
                if (db != null) cache[line.substringBeforeLast('\t')] = db
            }
        }
    }

    fun gainForDb(db: Float): Float = 10f.pow((TARGET_DB - db) / 20f).coerceIn(0.1f, 1f)

    /** Множитель амплитуды для файла: 1, пока нормализация выключена или замера ещё нет. */
    fun gain(file: File?): Float {
        if (!AudioFx.normalize || file == null) return 1f
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
        cache[key]?.let { return gainForDb(it) }
        val measure = analyzer ?: return 1f
        if (pending.add(key)) worker.execute {
            val db = try { measure(file) } catch (e: Throwable) { AppLog.error("Loudness.measure", e); null }
            // неудачу помним только до перезапуска
            cache[key] = db ?: TARGET_DB
            if (db != null) AppLog.logged("Loudness.save") { synchronized(cache) { cacheFile?.appendText("$key\t$db\n") } }
            for (l in listeners) AppLog.logged("Loudness.listener") { l() }
        }
        return 1f
    }
}
