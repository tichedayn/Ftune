package dev.ftune.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.unit.DpSize
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import java.io.File
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // Системный прокси (VPN в режиме прокси, корпоративный прокси). Нужно задать до первого сетевого запроса.
    System.setProperty("java.net.useSystemProxies", "true")
    AppLog.initialize(AppPaths.dataDir)
    // Отрисовка: на Windows пробуем OpenGL (DirectX у Skia оставляет белые/чёрные полосы при растягивании окна).
    // Если прошлый запуск с OpenGL не дошёл до окна (остался файл render_try), берём систему по умолчанию.
    // Принудительно: переменная FTUNE_RENDER=DIRECT3D | OPENGL | SOFTWARE.
    chooseRenderApi()
    // Не стирать фон окна при растягивании (иначе в новых областях мелькает белое); см. paintWindowBackground
    System.setProperty("sun.awt.noerasebackground", "true")
    // Аналог App.onCreate на Android
    NewPipe.init(NPDownloader)

    // Аналог «Поделиться → ссылка»: ftune.exe https://youtu.be/...
    val startUrl = args.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }

    // Уже запущена другая копия — показываем её окно (и передаём ссылку) и выходим, иначе в трее копились бы значки
    if (!SingleInstance.acquire(startUrl)) exitProcess(0)

    // файлы, которые не удалось стереть в прошлый раз (были заняты)
    PendingDelete.retry()

    val store = LibraryStore(AppPaths.storeFile)
    val customFrame = WinFrame.isWindows && store.customFrame
    // Встроенные движки: JavaFX (mp3, m4a, wav) и JavaSound (flac, ogg). VLC — только запасной, если установлен.
    val player = QueuePlayer(listOf(JfxEngine(), JavaSoundEngine(), VlcEngine()))
    SleepTimer.onExpire = { player.pause() }
    Hotkeys.init(player, store)
    Hotkeys.setGlobal(store.globalHotkeys)
    CleanPrefs.delaySec = store.cleanDelaySec
    CleanPrefs.pulse = store.cleanPulse
    CleanPrefs.persist = { store.cleanDelaySec = CleanPrefs.delaySec; store.cleanPulse = CleanPrefs.pulse }
    Pulse.enabled = store.pulseEnabled
    Pulse.strength = store.pulseStrength
    Pulse.bounce = store.coverBounce
    Pulse.sensitivity = store.pulseSensitivity
    Pulse.vocal = store.pulseVocal
    Pulse.persist = {
        store.pulseEnabled = Pulse.enabled; store.pulseStrength = Pulse.strength
        store.pulseSensitivity = Pulse.sensitivity; store.pulseVocal = Pulse.vocal; store.coverBounce = Pulse.bounce
    }
    AutoNames.restore(store.autoNames)
    AutoNames.persist = { store.autoNames = AutoNames.enabled }
    AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec, store.normalize)
    Loudness.attachCache(java.io.File(AppPaths.groupCoversDir.parentFile, "loudness.tsv"))
    Loudness.analyzer = ::measureLoudness
    AudioFx.persist = { store.saveAudioFx(AudioFx.eqEnabled, AudioFx.gains, AudioFx.crossfadeEnabled, AudioFx.crossfadeSec, AudioFx.normalize) }

    application {
        val icon = remember { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }
        var windowVisible by remember { mutableStateOf(true) }
        val trayOk = isTraySupported
        val windowState = rememberWindowState(width = 1000.dp, height = 760.dp)
        var showTick by remember { mutableIntStateOf(0) }
        var incomingUrl by remember { mutableStateOf<String?>(null) }

        // Вторая копия просит показать окно
        LaunchedEffect(Unit) {
            SingleInstance.listen { url ->
                SwingUtilities.invokeLater {
                    windowVisible = true
                    windowState.isMinimized = false
                    showTick++
                    if (!url.isNullOrBlank()) incomingUrl = url
                }
            }
        }

        // свёрнуто или спрятано в трей — анимации не гоняем
        SideEffect { WindowActivity.active = windowVisible && !windowState.isMinimized }

        val quit: () -> Unit = {
            // запоминаем, на каком треке и секунде остановились
            player.currentMediaItem?.let { item ->
                val dur = player.duration
                var pos = player.currentPosition
                if (dur > 0 && pos >= dur - 1500) pos = 0L
                store.savePlayback(File(item.mediaId).nameWithoutExtension, pos)
            }
            File(AppPaths.dataDir, "render_try").delete()
            SingleInstance.release()
            Hotkeys.setGlobal(false)
            player.release()
            JfxRuntime.shutdown()
            exitApplication()
        }

        // Значок в трее: левый клик — окно приложения, правый — мини-плеер
        val miniState = rememberDialogState(size = DpSize(300.dp, 158.dp))
        var miniVisible by remember { mutableStateOf(false) }
        var miniHiddenAt by remember { mutableLongStateOf(0L) }
        val openMain: () -> Unit = { windowVisible = true; windowState.isMinimized = false; showTick++ }
        // двойной левый клик по значку: окно открыто — прячем в трей, спрятано или свёрнуто — открываем
        val toggleMain: () -> Unit = {
            if (windowVisible && !windowState.isMinimized) windowVisible = false else openMain()
        }
        val hideMini: () -> Unit = {
            if (miniVisible) { miniVisible = false; miniHiddenAt = System.currentTimeMillis() }
        }
        if (trayOk) {
            val trayImage = remember { useResource("icon.png") { javax.imageio.ImageIO.read(it) } }
            val onQuit by rememberUpdatedState(quit)
            val onToggleMain by rememberUpdatedState(toggleMain)
            DisposableEffect(Unit) {
                val icon = java.awt.TrayIcon(trayImage, AppPaths.APP_NAME)
                icon.isImageAutoSize = true
                // двойной левый клик по значку: открыть / закрыть (убрать в трей) окно приложения
                icon.addActionListener { SwingUtilities.invokeLater { hideMini(); onToggleMain() } }
                icon.addMouseListener(object : java.awt.event.MouseAdapter() {
                    override fun mouseReleased(e: java.awt.event.MouseEvent) {
                        val px = e.xOnScreen
                        val py = e.yOnScreen
                        // левый клик ничего не делает: окно открывает/закрывает только двойной (см. addActionListener выше)
                        val right = e.button == java.awt.event.MouseEvent.BUTTON3 || e.isPopupTrigger
                        if (!right) return
                        SwingUtilities.invokeLater {
                            if (miniVisible) { hideMini(); return@invokeLater }
                            // только что закрылось само из-за потери фокуса от этого же клика — не открываем снова
                            if (System.currentTimeMillis() - miniHiddenAt < 350) return@invokeLater
                            val ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                            val gc = ge.screenDevices.map { it.defaultConfiguration }.firstOrNull { it.bounds.contains(px, py) }
                                ?: ge.defaultScreenDevice.defaultConfiguration
                            val bnd = gc.bounds
                            val ins = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc)
                            val ux = bnd.x + ins.left
                            val uy = bnd.y + ins.top
                            val uw = bnd.width - ins.left - ins.right
                            val uh = bnd.height - ins.top - ins.bottom
                            val w = 300
                            val h = 158
                            val x = (px - w / 2).coerceIn(ux + 8, maxOf(ux + 8, ux + uw - w - 8))
                            val y = if (py > uy + uh / 2) uy + uh - h - 12 else uy + 12
                            miniState.position = WindowPosition(x.dp, y.dp)
                            miniVisible = true
                        }
                    }
                })
                val tray = try { java.awt.SystemTray.getSystemTray().also { it.add(icon) } } catch (_: Throwable) { null }
                onDispose { try { tray?.remove(icon) } catch (loggedError: Throwable) { AppLog.error("Caught exception in Main.main", loggedError) } }
            }
            TrayMiniPlayer(
                visible = miniVisible,
                state = miniState,
                player = player,
                store = store,
                onFocusLost = hideMini,
                onOpenApp = { hideMini(); openMain() },
                onQuit = { hideMini(); onQuit() }
            )
        }

        val closeScope = rememberCoroutineScope()
        val requestClose: () -> Unit = {
            if (trayOk && store.trayOnClose) {
                // сначала обычная системная анимация сворачивания, потом окно прячется — как при обычном закрытии
                if (customFrame && WinFrame.ready) WinFrame.minimize() else windowState.isMinimized = true
                closeScope.launch { kotlinx.coroutines.delay(260); windowVisible = false }
            } else if (customFrame && WinFrame.ready) {
                // сначала анимация закрытия, потом выход
                WinFrame.hide()
                closeScope.launch { kotlinx.coroutines.delay(250); quit() }
            } else quit()
        }

        Window(
            onCloseRequest = requestClose,
            visible = windowVisible,
            state = windowState,
            title = AppPaths.APP_NAME,
            icon = icon,
            // По умолчанию родная рамка системы (см. NativeFrame.kt); в экспериментальном режиме — своя полоса (CustomFrame.kt)
            undecorated = customFrame,
            transparent = false,
            onPreviewKeyEvent = { BackHost.onKey(it) },
            onKeyEvent = { Hotkeys.onKey(it) }
        ) {
            window.minimumSize = Dimension(380, 560)
            var maximized by remember { mutableStateOf(false) }
            if (customFrame) {
                LaunchedEffect(Unit) {
                    var ok = false
                    repeat(40) {
                        if (!ok) {
                            ok = WinFrame.install(window)
                            if (!ok) kotlinx.coroutines.delay(100)
                        }
                    }
                    while (true) {
                        maximized = WinFrame.isZoomed()
                        kotlinx.coroutines.delay(250)
                    }
                }
            }
            // окно показано и отрисовка работает — снимаем пометку «пробная отрисовка OpenGL»
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(4000)
                File(AppPaths.dataDir, "render_try").delete()
            }
            var frameColors by remember { mutableStateOf<Triple<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, Boolean>?>(null) }
            // красим системный заголовок под тему; окно может быть ещё не готово — пробуем несколько раз
            LaunchedEffect(frameColors) {
                val (bg, fg, noBorder) = frameColors ?: return@LaunchedEffect
                if (customFrame) {
                    // своя полоса: системе нужны только скруглённые углы и цвет тонкой рамки
                    val edge = androidx.compose.ui.graphics.lerp(bg, fg, 0.22f)
                    repeat(20) {
                        if (applyRoundedFrame(window, edge)) return@LaunchedEffect
                        kotlinx.coroutines.delay(150)
                    }
                    return@LaunchedEffect
                }
                repeat(20) {
                    if (NativeTitleBar.apply(window, bg, fg, noBorder)) return@LaunchedEffect
                    kotlinx.coroutines.delay(150)
                }
            }
            // по запросу второй копии или из трея — выводим окно на передний план
            LaunchedEffect(showTick) {
                if (showTick > 0) {
                    window.toFront()
                    window.requestFocus()
                }
            }
            // плавное появление окна из трея
            val appear = remember { androidx.compose.animation.core.Animatable(1f) }
            LaunchedEffect(showTick) {
                if (showTick > 0) {
                    appear.snapTo(0f)
                    appear.animateTo(1f, androidx.compose.animation.core.tween(320))
                }
            }
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.graphicsLayer {
                alpha = appear.value
                scaleX = 0.94f + 0.06f * appear.value
                scaleY = scaleX
            }.trackActivity()) {
            App(
                store, player, startUrl,
                incomingUrl = incomingUrl,
                onIncomingConsumed = { incomingUrl = null },
                titleBar = { transparent, center ->
                    if (customFrame) AppTitleBar(icon, maximized, requestClose, windowState, transparent, center)
                    else AppTopStrip(transparent, center)
                },
                overlay = { if (customFrame) ResizeHandles(enabled = !maximized) },
                onFrameColors = { bg, fg, noBorder -> frameColors = Triple(bg, fg, noBorder) },
                onBackground = { c ->
                    // за кромкой кадра при растягивании не должно мелькать белое / чёрное
                    if (window.background != java.awt.Color(c.toArgb())) paintWindowBackground(window, c)
                },
                framed = false // рамку по форме окна рисует DWM, прямоугольная рамка приложения торчала из скруглённых углов
            )
            }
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
    incomingUrl: String? = null,
    onIncomingConsumed: () -> Unit = {},
    /** Полоса заголовка окна; параметр — «сделать прозрачной» (когда открыт плеер на весь экран). */
    titleBar: @Composable (transparent: Boolean, center: @Composable () -> Unit) -> Unit = { _, _ -> },
    overlay: @Composable BoxScope.() -> Unit = {},
    framed: Boolean = false,
    onBackground: (androidx.compose.ui.graphics.Color) -> Unit = {},
    onFrameColors: (androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, Boolean) -> Unit = { _, _, _ -> }
) {
    val systemDark = isSystemInDarkTheme()
    var dark by remember { mutableStateOf(store.dark ?: systemDark) }
    remember {
        val prefs = java.util.prefs.Preferences.userRoot().node("ftune")
        CustomColors.bind(prefs.get("customColors", null)) { prefs.put("customColors", it) }
    }
    var themeId by remember { mutableStateOf(store.theme) }
    var dynamicOn by remember { mutableStateOf(store.dynamicThemes) }
    val appTheme = AppTheme.byId(themeId).let { if (it == AppTheme.DYNAMIC) AppTheme.CLASSIC else it }
    var sharedUrl by remember { mutableStateOf(startUrl) }
    var playerOpen by remember { mutableStateOf(false) }

    // ссылка из второго запуска приложения
    LaunchedEffect(incomingUrl) {
        if (!incomingUrl.isNullOrBlank()) {
            sharedUrl = incomingUrl
            onIncomingConsumed()
        }
    }

    val dynamicTheme = dynamicOn
    val dynamicPick = rememberDynamicTheme(dynamicTheme)
    val shownTheme = if (dynamicTheme) dynamicPick else appTheme
    androidx.compose.runtime.SideEffect {
        WindowTheme.theme = shownTheme
        WindowTheme.shapes = appTheme
        WindowTheme.dark = dark
    }
    AppMaterialTheme(
        colorScheme = animatedScheme(appColorScheme(shownTheme, dark), if (dynamicTheme) DYNAMIC_FADE_MS else 350),
        shapes = appShapes(appTheme)
    ) {
      run {
        val bgColor = MaterialTheme.colorScheme.surface
        val stripColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
        val stripText = MaterialTheme.colorScheme.onSurface
        // Большой плеер: системный заголовок прозрачным сделать нельзя, поэтому окрашиваем его в цвет верха
        // размытого фона (средний цвет обложки под подложкой) и убираем рамку окна — граница не бросается в глаза.
        val coverAvg by produceState<androidx.compose.ui.graphics.Color?>(null, playerOpen) {
            if (!playerOpen) { value = null; return@produceState }
            var lastId: String? = null
            while (true) {
                val id = player.currentMediaItem?.mediaId
                if (id != lastId) {
                    lastId = id
                    value = withContext(Dispatchers.IO) { averageCoverColor(id) }
                }
                delay(500)
            }
        }
        val frameBg = if (playerOpen) coverAvg?.let { lerp(it, bgColor, 0.5f) } ?: bgColor else stripColor
        SideEffect {
            onBackground(bgColor)
            onFrameColors(frameBg, stripText, playerOpen)
        }
        Surface(
            Modifier.fillMaxSize(),
            // окно непрозрачное, поэтому углы прямые; тонкая рамка только у неразвёрнутого окна
            shape = RectangleShape,
            border = if (framed) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
        ) {
            Box(Modifier.fillMaxSize()) {
                // Экран занимает окно целиком; полоса заголовка лежит поверх него, поэтому плеер
                // (с размытым фоном трека) может заходить под неё, а сама полоса становится прозрачной.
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
                    theme = themeId,
                    onSetTheme = {
                        themeId = it
                        store.theme = it
                    },
                    dynamicThemes = dynamicOn,
                    onSetDynamicThemes = {
                        dynamicOn = it
                        store.dynamicThemes = it
                    },
                    sharedUrl = sharedUrl,
                    onSharedConsumed = { sharedUrl = null },
                    topInset = TITLE_BAR_HEIGHT,
                    onPlayerExpanded = { playerOpen = it },
                    titleBar = titleBar
                )
                ToastHost()
                overlay()
            }
        }
      }
    }
}

/** Средний цвет обложки трека (файл «имя.jpg» рядом с треком) или null, если обложки нет. */
private fun averageCoverColor(mediaId: String?): androidx.compose.ui.graphics.Color? {
    if (mediaId == null) return null
    return try {
        val f = File(mediaId)
        val cover = coverFile(f.parentFile, f.nameWithoutExtension).takeIf { it.exists() } ?: return null
        val img = javax.imageio.ImageIO.read(cover) ?: return null
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        val sx = (img.width / 24).coerceAtLeast(1)
        val sy = (img.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < img.height) {
            var x = 0
            while (x < img.width) {
                val p = img.getRGB(x, y)
                r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
                x += sx
            }
            y += sy
        }
        if (n == 0) null else androidx.compose.ui.graphics.Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    } catch (_: Throwable) {
        null
    }
}

private fun chooseRenderApi() {
    try {
        if (System.getProperty("skiko.renderApi") != null) return
        System.getenv("FTUNE_RENDER")?.takeIf { it.isNotBlank() }?.let {
            System.setProperty("skiko.renderApi", it.trim().uppercase())
            return
        }
        if (!WinFrame.isWindows) return
        AppPaths.dataDir.mkdirs()
        val trial = File(AppPaths.dataDir, "render_try")
        if (trial.exists()) return // прошлый запуск с OpenGL не дошёл до окна — остаёмся на DirectX
        trial.writeText("1")
        System.setProperty("skiko.renderApi", "OPENGL")
    } catch (loggedError: Throwable) { AppLog.error("Caught exception in Main.chooseRenderApi", loggedError) }
}
