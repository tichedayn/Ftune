package com.example.a1

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.schabi.newpipe.extractor.NewPipe
import java.awt.Dimension
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // Аналог App.onCreate на Android
    NewPipe.init(NPDownloader)

    // Аналог «Поделиться → ссылка»: ftune.exe https://youtu.be/...
    val startUrl = args.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }

    // файлы, которые не удалось стереть в прошлый раз (были заняты)
    PendingDelete.retry()

    val store = LibraryStore(AppPaths.storeFile)
    // Встроенные движки: JavaFX (mp3, m4a, wav) и JavaSound (flac, ogg). VLC — только запасной, если установлен.
    val player = QueuePlayer(listOf(JfxEngine(), JavaSoundEngine(), VlcEngine()))
    Hotkeys.init(player, store)
    Hotkeys.setGlobal(store.globalHotkeys)

    application {
        val icon = remember { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }
        var windowVisible by remember { mutableStateOf(true) }
        val trayOk = isTraySupported
        val windowState = rememberWindowState(width = 1000.dp, height = 760.dp)

        val quit: () -> Unit = {
            Hotkeys.setGlobal(false)
            player.release()
            JfxRuntime.shutdown()
            exitApplication()
        }

        if (trayOk) {
            Tray(
                icon = icon,
                tooltip = AppPaths.APP_NAME,
                onAction = { windowVisible = true; windowState.isMinimized = false },
                menu = {
                    Item("Открыть") { windowVisible = true; windowState.isMinimized = false }
                    Separator()
                    Item("Предыдущий") { player.seekToPreviousMediaItem() }
                    Item("Пауза / играть") { player.togglePlayPause() }
                    Item("Следующий") { player.seekToNextMediaItem() }
                    Separator()
                    Item("Выход") { quit() }
                }
            )
        }

        val requestClose: () -> Unit = {
            if (trayOk && store.trayOnClose) windowVisible = false else quit()
        }

        Window(
            onCloseRequest = requestClose,
            visible = windowVisible,
            state = windowState,
            title = AppPaths.APP_NAME,
            icon = icon,
            undecorated = true, // рамку и кнопки окна рисуем сами — см. WindowChrome.kt
            onPreviewKeyEvent = { BackHost.onKey(it) },
            onKeyEvent = { Hotkeys.onKey(it) }
        ) {
            window.minimumSize = Dimension(380, 560)
            val controller = remember(window) { WindowMaxController(window) }
            App(
                store, player, startUrl,
                titleBar = { AppTitleBar(icon, windowState, controller, requestClose) },
                overlay = { ResizeHandles(window, enabled = !controller.maximized) },
                framed = !controller.maximized
            )
        }
    }
    // потоки JavaFX и перехвата клавиш не должны держать процесс после закрытия окна
    exitProcess(0)
}

@Composable
fun App(
    store: LibraryStore,
    player: QueuePlayer,
    startUrl: String?,
    titleBar: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    framed: Boolean = false
) {
    val systemDark = isSystemInDarkTheme()
    var dark by remember { mutableStateOf(store.dark ?: systemDark) }
    var sharedUrl by remember { mutableStateOf(startUrl) }

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(
            Modifier.fillMaxSize().let {
                // тонкая рамка вокруг окна без системного оформления (в развёрнутом виде не нужна)
                if (framed) it.border(1.dp, MaterialTheme.colorScheme.outlineVariant) else it
            }
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    titleBar()
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Screen(
                            dir = AppPaths.libraryDir,
                            store = store,
                            player = player,
                            dark = dark,
                            onToggleTheme = {
                                dark = !dark
                                store.dark = dark
                            },
                            onSetDark = {
                                dark = it
                                store.dark = it
                            },
                            sharedUrl = sharedUrl,
                            onSharedConsumed = { sharedUrl = null }
                        )
                        ToastHost()
                    }
                }
                overlay()
            }
        }
    }
}
