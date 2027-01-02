package dev.ftune.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import dev.ftune.player.importer.PlaylistTrack
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistExtractor
import dev.ftune.player.importer.YandexMusicExtractor
import android.graphics.Bitmap

// ====================== Скачивание и поиск (NewPipeExtractor) ======================

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exo: ExoPlayer? = null
    private var fx: SoundEffects? = null
    private lateinit var store: LibraryStore

    private val shuffleCmd = androidx.media3.session.SessionCommand(CMD_SHUFFLE, Bundle.EMPTY)
    private val repeatCmd = androidx.media3.session.SessionCommand(CMD_REPEAT, Bundle.EMPTY)

    /** Кнопки «перемешать» и «повтор» в уведомлении; включённое состояние рисуется ярче выключенного. */
    private fun layout(): com.google.common.collect.ImmutableList<androidx.media3.session.CommandButton> {
        val shuffle = androidx.media3.session.CommandButton.Builder()
            .setDisplayName(tr("Перемешать"))
            .setIconResId(if (store.shuffle) R.drawable.ic_notif_shuffle_on else R.drawable.ic_notif_shuffle)
            .setSessionCommand(shuffleCmd)
            .build()
        val repeat = androidx.media3.session.CommandButton.Builder()
            .setDisplayName(tr("Повтор"))
            .setIconResId(
                when (store.repeatMode) {
                    REPEAT_ALL -> R.drawable.ic_notif_repeat_on
                    REPEAT_ONE -> R.drawable.ic_notif_repeat_one
                    else -> R.drawable.ic_notif_repeat
                }
            )
            .setSessionCommand(repeatCmd)
            .build()
        return com.google.common.collect.ImmutableList.of(shuffle, repeat)
    }

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(shuffleCmd)
                .add(repeatCmd)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .setCustomLayout(layout())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: Bundle
        ): ListenableFuture<androidx.media3.session.SessionResult> {
            val p = session.player
            when (customCommand.customAction) {
                CMD_SHUFFLE -> {
                    val on = !store.shuffle
                    store.shuffle = on
                    QueueManager(p).applyShuffle(on)
                }
                CMD_REPEAT -> {
                    val m = (store.repeatMode + 1) % 3
                    store.repeatMode = m
                    QueueManager(p).applyRepeat(m)
                }
                else -> return com.google.common.util.concurrent.Futures.immediateFuture(
                    androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_ERROR_NOT_SUPPORTED)
                )
            }
            PlaybackHub.modesChanged() // обновит кнопки в уведомлении и состояние в приложении
            return com.google.common.util.concurrent.Futures.immediateFuture(
                androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS)
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = LibraryStore(this)
        initAudioFx(this)
        val player = ExoPlayer.Builder(this, PulseRenderers(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo = player
        fx = SoundEffects(this, player) // эквалайзер и кроссфейд
        // сервис может стартовать без приложения (кнопки гарнитуры) — режимы берём из настроек
        QueueManager(player).applyRepeat(store.repeatMode)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
                item?.let { UserQueue.remove(it.mediaId) }
            }
        })
        player.shuffleModeEnabled = false

        // тап по уведомлению открывает приложение
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = android.app.PendingIntent.getActivity(
            this, 0, open,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player)
            .setCallback(Callback())
            .setSessionActivity(pending)
            .setCustomLayout(layout())
            .build()

        PlaybackHub.modesListener = { session?.setCustomLayout(layout()) }
        SleepTimer.onExpire = { player.pause() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        PlaybackHub.modesListener = null
        SleepTimer.cancel()
        SleepTimer.onExpire = null
        fx?.release()
        fx = null
        session?.run {
            player.release()
            release()
        }
        session = null
        exo = null
        super.onDestroy()
    }

    companion object {
        private const val CMD_SHUFFLE = "dev.ftune.player.SHUFFLE"
        private const val CMD_REPEAT = "dev.ftune.player.REPEAT"
    }
}
