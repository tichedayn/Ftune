package dev.ftune.player

import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import java.io.File

/**
 * Необязательный запасной движок: если на ПК установлен VLC 3.x, он доиграет то, что не умеют
 * встроенные (webm, opus и т.п.), и подстрахует, если встроенный не смог открыть файл.
 * Без VLC приложение полностью работает на встроенных движках. VLC запускается только при необходимости.
 */
private val QUIET_EXT = setOf("webm", "opus")

class VlcEngine : AudioEngine {
    override val name = "VLC"
    override var listener: EngineListener? = null

    private val factoryLazy = lazy {
        try { MediaPlayerFactory("--no-video") } catch (_: Throwable) { null }
    }
    private val mpLazy = lazy {
        factoryLazy.value?.mediaPlayers()?.newMediaPlayer()?.also { p ->
            p.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer) {
                    pushVolume(mediaPlayer) // выход звука уже создан — иначе VLC играет с уровнем прошлого трека
                    listener?.onPlaying(this@VlcEngine)
                }
                override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) { if (newCache >= 100f) pushVolume(mediaPlayer) }
                override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
                    if (newTime < 2000L) pushVolume(mediaPlayer)
                }
                override fun paused(mediaPlayer: MediaPlayer) { listener?.onPaused(this@VlcEngine) }
                override fun finished(mediaPlayer: MediaPlayer) { listener?.onFinished(this@VlcEngine) }
                override fun error(mediaPlayer: MediaPlayer) { listener?.onError(this@VlcEngine) }
            })
        }
    }
    private val mp: MediaPlayer? get() = mpLazy.value

    override val available: Boolean get() = mp != null
    override fun supports(file: File) = true

    override val isPlaying: Boolean get() = if (mpLazy.isInitialized()) mp?.status()?.isPlaying == true else false
    override val position: Long get() = if (mpLazy.isInitialized()) (mp?.status()?.time() ?: 0L).coerceAtLeast(0L) else 0L
    override val length: Long get() = if (mpLazy.isInitialized()) mp?.status()?.length() ?: -1L else -1L

    override fun load(file: File, autoPlay: Boolean) {
        val p = mp ?: run { listener?.onError(this); return }
        boost = if (file.extension.lowercase() in QUIET_EXT) 1.8 else 1.0 // +5 дБ
        // file:///… — безопасно для кириллицы и символов # % ? в названиях
        val mrl = file.toPath().toUri().toASCIIString()
        if (autoPlay) p.media().play(mrl) else p.media().prepare(mrl)
        pushVolume(p)
    }

    override fun resume() { try { mp?.controls()?.play() } catch (loggedError: Throwable) { AppLog.error("Caught exception in VlcEngine.VlcEngine.<init>", loggedError) } }
    override fun pause() { try { mp?.controls()?.setPause(true) } catch (loggedError: Throwable) { AppLog.error("Caught exception in VlcEngine.VlcEngine.<init> #2", loggedError) } }
    override fun stop() { if (mpLazy.isInitialized()) try { mp?.controls()?.stop() } catch (loggedError: Throwable) { AppLog.error("Caught exception in VlcEngine.VlcEngine.<init> #3", loggedError) } }
    override fun seek(ms: Long) { try { mp?.controls()?.setTime(ms.coerceAtLeast(0L)) } catch (loggedError: Throwable) { AppLog.error("Caught exception in VlcEngine.VlcEngine.<init> #4", loggedError) } }
    @Volatile private var volume = DEFAULT_VOLUME
    /** webm/opus заметно тише m4a и mp3: для них громкость VLC (100 = без усиления, максимум 200) умножается на этот коэффициент. */
    @Volatile private var boost = 1.0

    private fun pushVolume(p: MediaPlayer) {
        try {
            p.audio().isMute = false
            val v = (volumeGain(volume) * 100 * boost).toInt().coerceIn(0, 200)
            if (p.audio().volume() != v) p.audio().setVolume(v)
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in VlcEngine.pushVolume", loggedError) }
    }

    override fun setVolume(v: Int) {
        volume = v.coerceIn(0, 100)
        if (mpLazy.isInitialized()) AppLog.logged("VlcEngine.setVolume") { mp?.let { pushVolume(it) } }
    }

    override fun release() {
        if (mpLazy.isInitialized()) {
            AppLog.logged("VlcEngine.release") { mp?.controls()?.stop() }
            AppLog.logged("VlcEngine.release #2") { mp?.release() }
        }
        if (factoryLazy.isInitialized()) AppLog.logged("VlcEngine.release #3") { factoryLazy.value?.release() }
    }
}
