package dev.ftune.player

import android.content.Context
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val QUIET_FORMAT_GAIN_MB = 500 // +5 дБ для webm/opus

/** Связь настроек звука с хранилищем: один раз на процесс, из Application и из сервиса. */
private var fxReady = false

@Synchronized
fun initAudioFx(ctx: Context) {
    if (fxReady) return
    fxReady = true
    val store = LibraryStore(ctx.applicationContext)
    AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec, store.normalize)
    Pulse.enabled = store.pulseEnabled
    Pulse.strength = store.pulseStrength
    Pulse.sensitivity = store.pulseSensitivity
    Pulse.vocal = store.pulseVocal
    Pulse.bounce = store.coverBounce
    Pulse.persist = {
        store.pulseEnabled = Pulse.enabled; store.pulseStrength = Pulse.strength
        store.pulseSensitivity = Pulse.sensitivity; store.pulseVocal = Pulse.vocal; store.coverBounce = Pulse.bounce
    }
    CleanPrefs.delaySec = store.cleanDelaySec
    CleanPrefs.pulse = store.cleanPulse
    CleanPrefs.persist = { store.cleanDelaySec = CleanPrefs.delaySec; store.cleanPulse = CleanPrefs.pulse }
    AutoNames.restore(store.autoNames)
    AutoNames.persist = { store.autoNames = AutoNames.enabled }
    Loudness.attachCache(java.io.File(ctx.filesDir, "loudness.tsv"))
    Loudness.analyzer = ::measureLoudness
    AudioFx.persist = {
        store.normalize = AudioFx.normalize
        store.eqEnabled = AudioFx.eqEnabled
        store.eqGainsRaw = AudioFx.encode(AudioFx.gains)
        store.crossfadeEnabled = AudioFx.crossfadeEnabled
        store.crossfadeSec = AudioFx.crossfadeSec
    }
}

/**
 * Эквалайзер системы (android.media.audiofx) на аудиосессии одного плеера. У разных телефонов разное число полос
 * (обычно 5), поэтому наши 10 полос пересчитываются в усиление на центральной частоте каждой полосы устройства.
 */
private class EqAttach(private val player: ExoPlayer) {
    private var eq: Equalizer? = null
    private var boost: LoudnessEnhancer? = null
    private var sessionId = C.AUDIO_SESSION_ID_UNSET

    /** Подцепляется к текущей сессии плеера и применяет настройки. Вызывать из потока плеера. */
    fun sync() {
        val id = player.audioSessionId
        if (id != sessionId) {
            releaseEq()
            sessionId = id
        }
        syncBoost()
        if (!AudioFx.eqEnabled) {
            AppLog.logged("SoundEffects.sync") { eq?.setEnabled(false) }
            return
        }
        if (eq == null && sessionId != C.AUDIO_SESSION_ID_UNSET) {
            eq = try { Equalizer(0, sessionId) } catch (_: Throwable) { null }
        }
        val e = eq ?: return
        try {
            val range = e.bandLevelRange
            val lo = range[0].toInt()
            val hi = range[1].toInt()
            val g = AudioFx.gains
            for (b in 0 until e.numberOfBands.toInt()) {
                val hz = e.getCenterFreq(b.toShort()) / 1000.0
                val mb = (AudioFx.gainAt(hz, g) * 100f).toInt().coerceIn(lo, hi)
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.setEnabled(true)
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in SoundEffects.sync #2", loggedError) }
    }

    /**
     * webm/opus из YouTube звучат заметно тише m4a и mp3, поэтому для них включается усиление уровня
     * (LoudnessEnhancer ещё и ограничивает пики, так что клиппинга нет). Для остальных форматов оно выключено.
     */
    private fun syncBoost() {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        val quiet = isQuietFormat(player.currentMediaItem)
        if (!quiet) {
            AppLog.logged("SoundEffects.syncBoost") { boost?.setEnabled(false) }
            return
        }
        if (boost == null) boost = try { LoudnessEnhancer(sessionId) } catch (_: Throwable) { null }
        try {
            boost?.setTargetGain(QUIET_FORMAT_GAIN_MB)
            boost?.setEnabled(true)
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in SoundEffects.syncBoost #2", loggedError) }
    }

    private fun isQuietFormat(item: MediaItem?): Boolean {
        val ext = item?.localConfiguration?.uri?.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
        return ext == "webm" || ext == "opus"
    }

    private fun releaseEq() {
        AppLog.logged("SoundEffects.releaseEq") { eq?.release() }
        eq = null
        AppLog.logged("SoundEffects.releaseEq #2") { boost?.release() }
        boost = null
    }

    fun release() {
        releaseEq()
        sessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

/**
 * Эффекты основного плеера: эквалайзер и кроссфейд.
 *
 * Кроссфейд устроен так, чтобы очередь, уведомление и история не заметили подвоха: за [AudioFx.crossfadeMs] до конца
 * трека рядом поднимается второй, «хвостовой» плеер с тем же файлом с той же секунды, а основной плеер переходит
 * к следующему треку обычным seekToNextMediaItem. Основной нарастает с нуля, хвост затухает; потом хвост закрывается.
 * Заранее (за несколько секунд) хвост только готовится, чтобы в момент перехода не было провала.
 */
class SoundEffects(private val ctx: Context, private val main: ExoPlayer) {
    private val handler = Handler(Looper.getMainLooper())
    private val mainEq = EqAttach(main)
    private var tail: ExoPlayer? = null
    private var tailEq: EqAttach? = null
    private var fading = false
    private var ignoreTransition = false
    private var fadeStart = 0L
    private var fadeMs = 0L
    /** Трек, для которого кроссфейд не получился (хвост не успел подготовиться): переходим как обычно. */
    private var skipId: String? = null
    private var ticking = false
    private var released = false

    private val attrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    /** Поправка нормализации для трека, загруженного в плеер. */
    private fun level(p: ExoPlayer): Float {
        val uri = p.currentMediaItem?.localConfiguration?.uri
        val path = if (uri?.scheme == null || uri.scheme == "file") uri?.path else null
        return Loudness.gain(path?.let { java.io.File(it) })
    }

    private fun applyLevel() {
        if (fading) return // во время перехода громкость ведёт stepFade
        main.volume = level(main)
        tail?.let { it.volume = level(it) }
    }

    private val loudnessListener: () -> Unit = { handler.post { if (!released) applyLevel() } }

    private val fxListener: () -> Unit = {
        handler.post {
            if (!released) {
                mainEq.sync()
                tailEq?.sync()
                applyLevel()
                if (!AudioFx.crossfadeEnabled) cancelFade()
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (released) return
            AppLog.logged("SoundEffects.run") { step() }
            if (ticking) handler.postDelayed(this, if (fading) 40L else 150L)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                mainEq.sync()
                if (!ticking) { ticking = true; handler.post(ticker) }
            } else if (!main.playWhenReady) {
                // настоящая пауза (а не короткая буферизация при переходе): хвост обрывается, новый трек остаётся
                cancelFade()
                ticking = false
                handler.removeCallbacks(ticker)
                dropTail()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) mainEq.sync() // сессия могла смениться вместе с треком
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            mainEq.sync() // эффект привязан к сессии: новая сессия — эквалайзер надо создать заново
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            skipId = null
            mainEq.sync() // у webm/opus другое усиление, чем у остальных форматов
            applyLevel()
            if (fading) {
                if (ignoreTransition) ignoreTransition = false else cancelFade() // сменили трек вручную
            } else {
                dropTail() // подготовленный хвост относился к прежнему треку
            }
        }
    }

    init {
        main.addListener(listener)
        AudioFx.listeners += fxListener
        Loudness.listeners += loudnessListener
        mainEq.sync()
        applyLevel()
        if (main.isPlaying) { ticking = true; handler.post(ticker) }
    }

    private fun step() {
        if (fading) { stepFade(); return }
        val ms = AudioFx.crossfadeMs()
        if (ms <= 0L || !main.isPlaying || main.repeatMode == Player.REPEAT_MODE_ONE || !main.hasNextMediaItem()) {
            dropTail()
            return
        }
        val id = main.currentMediaItem?.mediaId
        if (id != null && id == skipId) return
        val dur = main.duration
        if (dur == C.TIME_UNSET || dur <= 0L) return
        val fade = minOf(ms, dur / 3) // на коротких треках кроссфейд не длиннее трети трека
        if (fade < 500L) return
        val remaining = dur - main.currentPosition
        if (remaining > fade + PREPARE_AHEAD_MS) { dropTail(); return }
        if (tail == null) prepareTail()
        if (remaining <= fade) startFade(fade)
    }

    private fun prepareTail() {
        val item = main.currentMediaItem ?: return
        try {
            val t = ExoPlayer.Builder(ctx).setAudioAttributes(attrs, false).build()
            t.setMediaItem(item, main.currentPosition)
            t.volume = level(t)
            t.playWhenReady = false
            t.prepare()
            tail = t
            tailEq = EqAttach(t).also { it.sync() }
        } catch (_: Throwable) {
            dropTail()
        }
    }

    private fun startFade(fade: Long) {
        val t = tail ?: return
        if (t.playbackState != Player.STATE_READY) {
            skipId = main.currentMediaItem?.mediaId // не успел подготовиться — обычный переход без наложения
            dropTail()
            return
        }
        t.seekTo(main.currentPosition + 40L)
        t.volume = level(t)
        t.play()
        fading = true
        ignoreTransition = true
        fadeMs = fade
        fadeStart = SystemClock.elapsedRealtime()
        main.volume = 0f
        main.seekToNextMediaItem()
    }

    private fun stepFade() {
        val x = ((SystemClock.elapsedRealtime() - fadeStart).toDouble() / fadeMs).coerceIn(0.0, 1.0)
        main.volume = sin(x * PI / 2).toFloat() * level(main)
        tail?.let { it.volume = cos(x * PI / 2).toFloat() * level(it) }
        if (x >= 1.0) endFade()
    }

    private fun endFade() {
        fading = false
        ignoreTransition = false
        main.volume = level(main)
        dropTail()
    }

    private fun cancelFade() {
        if (!fading) return
        endFade()
    }

    private fun dropTail() {
        val t = tail
        val e = tailEq
        tail = null
        tailEq = null
        AppLog.logged("SoundEffects.dropTail") { e?.release() }
        AppLog.logged("SoundEffects.dropTail #2") { t?.release() }
    }

    fun release() {
        released = true
        ticking = false
        handler.removeCallbacksAndMessages(null)
        AudioFx.listeners -= fxListener
        Loudness.listeners -= loudnessListener
        AppLog.logged("SoundEffects.release") { main.removeListener(listener) }
        AppLog.logged("SoundEffects.release #2") { main.volume = 1f }
        dropTail()
        mainEq.release()
    }

    private companion object {
        const val PREPARE_AHEAD_MS = 4000L
    }
}
