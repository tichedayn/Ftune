package dev.ftune.player

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Очередь воспроизведения поверх нескольких звуковых движков (см. AudioEngine).
 * Для каждого файла берётся первый подходящий движок; если он не смог открыть файл,
 * пробуется следующий (например, VLC, если он установлен).
 *
 * Очередью, повтором и переходами управляем сами (как ExoPlayer на Android):
 *  - повтор «один трек» перезапускает тот же файл;
 *  - повтор «весь список» после последнего трека начинает сначала;
 *  - кнопки «вперёд/назад» при включённом повторе ходят по кругу.
 */
class QueuePlayer(private val engines: List<AudioEngine>) : Player {
    /** Есть ли хоть один рабочий движок. */
    val available: Boolean get() = engines.any { it.available }

    @Volatile private var active: AudioEngine? = null
    private val tried = HashSet<AudioEngine>()

    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "queue-player").apply { isDaemon = true }
    }
    private val listeners = CopyOnWriteArrayList<Player.Listener>()
    private val lock = Any()
    private val items = ArrayList<MediaItem>()
    private var index = 0
    private var loadedId: String? = null
    private var playWhenReady = false
    private var ended = false
    private var errorStreak = 0
    private var lastPlaying = false
    @Volatile private var generation = 0
    /** Поколение, для которого переход (кроссфейд) уже рассмотрен: второй раз за тот же трек не срабатываем. */
    @Volatile private var xfadeDoneGen = -1
    /** Случайный порядок: id всех треков, каждый ровно один раз за круг. */
    private val order = ArrayList<String>()

    override var volume: Int = 100
        set(value) {
            field = value.coerceIn(0, 100)
            exec.execute { applyVolume() }
        }

    /** Движок мог начать трек с прежним уровнем (особенно после смены трека) — подтверждаем уровень ползунка. */
    private fun reapplyVolumeSoon() {
        for (delay in longArrayOf(120L, 400L, 1000L)) {
            volumeTimer.schedule(object : java.util.TimerTask() {
                override fun run() { try { applyVolume() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:51", loggedError) } }
            }, delay)
        }
    }
    private val volumeTimer = java.util.Timer("volume-reapply", true)

    private fun applyVolume() {
        for (e in engines) try { e.setVolume(volume) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:58", loggedError) }
    }

    override var repeatMode: Int = Player.REPEAT_MODE_OFF
    override var shuffleModeEnabled: Boolean = false
        set(value) {
            synchronized(lock) {
                val changed = field != value
                field = value
                if (changed) rebuildOrder()
            }
        }

    /** Новый случайный порядок из всех треков; текущий (если есть) идёт первым. */
    private fun rebuildOrder(firstId: String? = items.getOrNull(index)?.mediaId, avoid: String? = null) {
        order.clear()
        val ids = items.map { it.mediaId }.distinct().toMutableList()
        ids.shuffle()
        if (firstId != null && ids.remove(firstId)) {
            ids.add(0, firstId)
        } else if (avoid != null && ids.size > 1 && ids[0] == avoid) {
            // новый круг не должен начинаться с трека, которым закончился прошлый
            java.util.Collections.swap(ids, 0, 1 + kotlin.random.Random.nextInt(ids.size - 1))
        }
        order.addAll(ids)
    }

    /** Позиция id в случайном порядке; если трека там нет — порядок строится заново. */
    private fun orderPos(id: String): Int {
        var p = order.indexOf(id)
        if (p < 0) {
            rebuildOrder(firstId = id)
            p = 0
        }
        return p
    }

    override fun markUpNext(mediaId: String) {
        synchronized(lock) {
            val cur = items.getOrNull(index)?.mediaId ?: return
            order.remove(mediaId)
            order.add(orderPos(cur) + 1, mediaId)
        }
    }

    init {
        val l = object : EngineListener {
            override fun onPlaying(e: AudioEngine) {
                if (e !== active) return
                errorStreak = 0
                setPlaying(true)
                // громкость могла сброситься при смене трека: применяем сразу и ещё несколько раз сразу после старта
                exec.execute { applyVolume() }
                reapplyVolumeSoon()
            }

            override fun onPaused(e: AudioEngine) {
                if (e === active) setPlaying(false)
            }

            // В колбэках движков нельзя вызывать плеер напрямую — уходим в свой поток.
            override fun onFinished(e: AudioEngine) {
                if (e !== active) return
                val token = generation
                exec.execute { if (token == generation) onTrackFinished() }
            }

            override fun onError(e: AudioEngine) {
                if (e !== active) return
                val token = generation
                exec.execute { if (token == generation) onEngineError() }
            }
        }
        for (e in engines) e.listener = l
    }

    // ---------------- Кроссфейд ----------------

    private val xfadeTimer = java.util.Timer("crossfade-watch", true)

    init {
        xfadeTimer.schedule(object : java.util.TimerTask() {
            override fun run() { try { checkCrossfade() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:140", loggedError) } }
        }, 300L, 150L)
    }

    /**
     * За время кроссфейда до конца трека запускаем следующий, а текущий уходит в затухание.
     * Только для автоматического перехода: кнопки «вперёд/назад» и выбор трека переключают сразу.
     */
    private fun checkCrossfade() {
        val want = AudioFx.crossfadeMs()
        if (want <= 0L || !playWhenReady || ended) return
        if (repeatMode == Player.REPEAT_MODE_ONE) return
        val eng = active ?: return
        if (!eng.isPlaying) return
        val token = generation
        if (xfadeDoneGen == token) return
        val len = duration
        if (len <= 0L) return
        val fade = minOf(want, len / 3) // на коротких треках кроссфейд не длиннее трети трека
        if (fade < 500L || len - currentPosition > fade) return
        exec.execute {
            synchronized(lock) {
                if (token != generation || xfadeDoneGen == token || !playWhenReady) return@execute
                xfadeDoneGen = token
                val n = nextIndex() ?: return@execute
                errorStreak = 0
                moveTo(n)
                startCurrent(true, fade)
            }
        }
    }

    // ---------------- Состояние ----------------

    override val isPlaying: Boolean get() = active?.isPlaying == true
    override val currentPosition: Long get() = (active?.position ?: 0L).coerceAtLeast(0L)
    /**
     * Длительность: берём бóльшее из того, что говорит движок и что записано в заголовке файла.
     * Движок (особенно JavaFX у mp3 без точного заголовка) иногда занижает её, например «0:10»
     * у трека на несколько минут. Если позиция уже ушла дальше — длительность не может быть меньше.
     */
    override val duration: Long
        get() {
            val engineLen = active?.length ?: -1L
            val id = loadedId
            val probed = if (id != null) DurationProbe.get(id) else -1L
            val best = maxOf(engineLen, probed)
            if (best <= 0L) return -1L
            return maxOf(best, currentPosition)
        }
    override val level: Float get() = if (isPlaying) (active?.level ?: 0f) else 0f
    override val mediaItemCount: Int get() = synchronized(lock) { items.size }
    override val currentMediaItemIndex: Int get() = synchronized(lock) { index }
    override val currentMediaItem: MediaItem? get() = synchronized(lock) { items.getOrNull(index) }

    override fun getMediaItemAt(index: Int): MediaItem = synchronized(lock) { items[index] }

    /** Без побочных эффектов (порядок не перестраивается): в случайном режиме после конца порядка вернёт null. */
    override fun peekNextMediaItem(): MediaItem? = synchronized(lock) {
        if (items.isEmpty()) return@synchronized null
        val cur = index.coerceIn(0, items.lastIndex)
        if (shuffleModeEnabled) {
            val pos = order.indexOf(items[cur].mediaId)
            if (pos < 0) return@synchronized null
            val nextId = order.getOrNull(pos + 1) ?: return@synchronized null
            items.firstOrNull { it.mediaId == nextId }
        } else {
            items[if (cur < items.lastIndex) cur + 1 else 0]
        }
    }

    private fun setPlaying(v: Boolean) {
        if (v == lastPlaying) return
        lastPlaying = v
        for (l in listeners) l.onIsPlayingChanged(v)
    }

    private fun notifyTransition(item: MediaItem?) {
        for (l in listeners) l.onMediaItemTransition(item, 0)
    }

    // ---------------- Запуск файла ----------------

    /** Вызывать под lock или из exec. Грузит items[index] в первый подходящий движок. */
    private fun startCurrent(autoPlay: Boolean, fadeMs: Long = 0L) {
        val item = items.getOrNull(index) ?: return
        generation++
        ended = false
        loadedId = item.mediaId
        // уже скачанные HLS-треки с неверной длительностью в заголовке чиним при первом запуске
        if (Mp4Duration.repair(item.file)) DurationProbe.forget(item.mediaId)
        DurationProbe.request(item.mediaId, item.file)
        tried.clear()
        if (!loadWithNextEngine(item, autoPlay, fadeMs)) {
            Toaster.show(unsupportedMessage(item))
            val token = generation
            exec.execute { if (token == generation) onTrackError() }
        }
        notifyTransition(item)
    }

    /** false — ни один оставшийся движок не умеет играть этот файл. */
    private fun loadWithNextEngine(item: MediaItem, autoPlay: Boolean, fadeMs: Long = 0L): Boolean {
        val eng = engines.firstOrNull { it.available && it !in tried && it.supports(item.file) } ?: return false
        tried += eng
        val prev = active
        active = eng
        // тот же движок и он умеет кроссфейд — наложение; иначе обычный переход
        val crossfaded = fadeMs > 0L && prev === eng && autoPlay &&
            (try { eng.crossfadeTo(item.file, fadeMs) } catch (_: Throwable) { false })
        if (crossfaded) {
            try { eng.setVolume(volume) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:251", loggedError) }
            return true
        }
        if (prev != null && prev !== eng) try { prev.stop() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:254", loggedError) }
        try { eng.setVolume(volume) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:255", loggedError) }
        eng.load(item.file, autoPlay)
        try { eng.setVolume(volume) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:257", loggedError) } // и после load: у нового плеера уровень бывает сброшен
        return true
    }

    private fun unsupportedMessage(item: MediaItem): String =
        if (!available) tr("Не удалось запустить звук: нет рабочего движка воспроизведения")
        else tr("Не удалось воспроизвести «{0}» (.{1}). Для этого формата нужен VLC (videolan.org)", item.title, item.file.extension)

    private fun stopAll() {
        generation++
        playWhenReady = false
        loadedId = null
        ended = false
        try { active?.stop() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:270", loggedError) }
        setPlaying(false)
        notifyTransition(null)
    }

    /**
     * Следующий трек в случайном порядке. Когда порядок доигран — строится новый
     * случайный порядок (если включён повтор или wrap=true), иначе null.
     */
    private fun nextShuffled(wrap: Boolean): Int? {
        if (items.isEmpty()) return null
        val curId = items[index.coerceIn(0, items.lastIndex)].mediaId
        val pos = orderPos(curId)
        if (pos + 1 < order.size) return idToIndex(order[pos + 1])
        if (!wrap && repeatMode == Player.REPEAT_MODE_OFF) return null
        rebuildOrder(firstId = null, avoid = curId)
        return idToIndex(order[0])
    }

    private fun prevShuffled(): Int {
        val curId = items[index.coerceIn(0, items.lastIndex)].mediaId
        val pos = orderPos(curId)
        return idToIndex(if (pos > 0) order[pos - 1] else order.last())
    }

    private fun idToIndex(id: String): Int = items.indexOfFirst { it.mediaId == id }.coerceAtLeast(0)

    private fun nextIndex(): Int? {
        if (items.isEmpty()) return null
        if (shuffleModeEnabled) return nextShuffled(wrap = false)
        return when {
            index + 1 <= items.lastIndex -> index + 1
            repeatMode != Player.REPEAT_MODE_OFF -> 0
            else -> null
        }
    }

    private fun moveTo(n: Int) {
        index = n
    }

    private fun onTrackFinished() = synchronized(lock) {
        errorStreak = 0
        if (items.isEmpty()) return@synchronized
        if (repeatMode == Player.REPEAT_MODE_ONE) {
            startCurrent(true)
            return@synchronized
        }
        val n = nextIndex()
        if (n != null) {
            moveTo(n)
            playWhenReady = true
            startCurrent(true)
        } else {
            ended = true
            playWhenReady = false
            setPlaying(false)
        }
    }

    /** Движок не смог открыть файл: пробуем другой движок, иначе пропускаем трек. */
    private fun onEngineError() = synchronized(lock) {
        val item = items.getOrNull(index)
        if (item != null && loadWithNextEngine(item, playWhenReady)) return@synchronized
        if (item != null) Toaster.show(unsupportedMessage(item))
        onTrackError()
    }

    /** Файл не открылся: пропускаем его, но не крутимся бесконечно, если сломано всё. */
    private fun onTrackError() = synchronized(lock) {
        errorStreak++
        if (items.isEmpty() || errorStreak > items.size) {
            errorStreak = 0
            ended = true
            setPlaying(false)
            return@synchronized
        }
        val n = nextIndex()
        if (n != null && n != index) {
            index = n
            startCurrent(true)
        } else {
            ended = true
            setPlaying(false)
        }
    }

    // ---------------- Управление ----------------

    override fun prepare() {}

    override fun play() {
        playWhenReady = true
        exec.execute {
            synchronized(lock) {
                val cur = items.getOrNull(index) ?: return@execute
                if (ended || loadedId != cur.mediaId) startCurrent(true)
                else active?.resume()
            }
        }
    }

    override fun pause() {
        playWhenReady = false
        exec.execute { try { active?.pause() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:374", loggedError) } }
    }

    override fun seekTo(positionMs: Long) {
        exec.execute {
            synchronized(lock) {
                xfadeDoneGen = -1
                // доигравший трек не перематывается — сначала запускаем заново
                if (ended) {
                    playWhenReady = true
                    startCurrent(true)
                }
                try { active?.seek(positionMs.coerceAtLeast(0L)) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:386", loggedError) }
            }
        }
    }

    override fun togglePlayPause() {
        if (playWhenReady && !ended) pause() else play()
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        exec.execute {
            synchronized(lock) {
                if (items.isEmpty()) return@execute
                index = mediaItemIndex.coerceIn(0, items.lastIndex)
                startCurrent(playWhenReady)
            }
        }
    }

    // Кнопки всегда ходят по кругу и сразу включают трек, при любом режиме повтора.
    override fun seekToNextMediaItem() {
        exec.execute {
            synchronized(lock) {
                if (items.isEmpty()) return@execute
                val n = if (shuffleModeEnabled) nextShuffled(wrap = true) ?: 0
                else if (index < items.lastIndex) index + 1 else 0
                moveTo(n)
                playWhenReady = true
                startCurrent(true)
            }
        }
    }

    /** Всегда включает предыдущий трек, а не начинает текущий сначала. */
    override fun seekToPreviousMediaItem() {
        exec.execute {
            synchronized(lock) {
                if (items.isEmpty()) return@execute
                index = if (shuffleModeEnabled) prevShuffled()
                else if (index > 0) index - 1 else items.lastIndex
                playWhenReady = true
                startCurrent(true)
            }
        }
    }

    // ---------------- Очередь ----------------

    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        synchronized(lock) {
            this.items.clear()
            this.items.addAll(items)
            index = if (items.isEmpty()) 0 else startIndex.coerceIn(0, items.lastIndex)
            rebuildOrder()
            loadedId = null // следующий play() заново загрузит трек, даже если id тот же
            ended = false
        }
    }

    override fun restore(items: List<MediaItem>, index: Int, positionMs: Long) {
        exec.execute {
            synchronized(lock) {
                if (items.isEmpty()) return@execute
                this.items.clear()
                this.items.addAll(items)
                this.index = index.coerceIn(0, items.lastIndex)
                rebuildOrder()
                playWhenReady = false
                startCurrent(false)
                if (positionMs > 0L) try { active?.seek(positionMs) } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:455", loggedError) }
            }
        }
    }

    override fun addMediaItem(index: Int, item: MediaItem) = addMediaItems(index, listOf(item))

    override fun addMediaItems(items: List<MediaItem>) {
        synchronized(lock) {
            this.items.addAll(items)
            for (it in items) if (it.mediaId !in order) order.add(it.mediaId)
        }
    }

    override fun addMediaItems(index: Int, items: List<MediaItem>) {
        synchronized(lock) {
            val at = index.coerceIn(0, this.items.size)
            this.items.addAll(at, items)
            if (at <= this.index && this.items.size > items.size) this.index += items.size
            for (it in items) if (it.mediaId !in order) order.add(it.mediaId)
            Unit
        }
    }

    override fun removeMediaItem(index: Int) = removeMediaItems(index, index + 1)

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        synchronized(lock) {
            val f = fromIndex.coerceIn(0, items.size)
            val t = toIndex.coerceIn(f, items.size)
            if (f == t) return
            val removedCurrent = index in f until t
            for (i in t - 1 downTo f) {
                val id = items.removeAt(i).mediaId
                if (items.none { it.mediaId == id }) order.remove(id)
            }
            if (items.isEmpty()) {
                index = 0
                stopAll()
            } else if (removedCurrent) {
                // как в ExoPlayer: на место удалённого встаёт следующий трек
                if (f <= items.lastIndex) {
                    index = f
                    startCurrent(playWhenReady)
                } else {
                    index = items.lastIndex
                    stopAll()
                }
            } else if (index >= t) {
                index -= (t - f)
            }
            Unit
        }
    }

    // ---------------- Слушатели / освобождение ----------------

    /** Если загруженный (играет, на паузе или доигран) файл входит в список — закрыть его в движке. */
    override fun releaseFiles(files: Collection<java.io.File>) {
        val paths = files.map { it.absolutePath }.toSet()
        val eng: AudioEngine?
        synchronized(lock) {
            val id = loadedId
            if (id == null || id !in paths) return
            eng = active
            generation++ // события закрываемого файла больше не нужны
            loadedId = null
            ended = true // playWhenReady не трогаем: после удаления играющего трека пойдёт следующий
        }
        try { eng?.stopBlocking() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:524", loggedError) }
        setPlaying(false)
    }

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
    }

    override fun release() {
        try { xfadeTimer.cancel() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:537", loggedError) }
        try { exec.shutdownNow() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:538", loggedError) }
        for (e in engines) try { e.release() } catch (loggedError: Throwable) { AppLog.error("Caught exception in QueuePlayer.kt:539", loggedError) }
    }
}
