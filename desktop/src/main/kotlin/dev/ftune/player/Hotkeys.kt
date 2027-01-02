package dev.ftune.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.github.kwhat.jnativehook.GlobalScreen
import com.github.kwhat.jnativehook.NativeInputEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import java.util.logging.Logger
import java.awt.event.KeyEvent as AwtKeyEvent

/** Действия, на которые можно повесить сочетание клавиш. «Голые» клавиши действуют только в окне; при свёрнутом — с Ctrl+Alt, чтобы не мешать печатать в других программах. */
enum class HotkeyAction(val id: String, private val key: String, val defWindow: String, val defGlobal: String) {
    PLAY_PAUSE("play_pause", "Пауза", "SPACE", "ctrl+alt+SPACE"),
    NEXT("next", "Следующий", "RIGHT", "ctrl+alt+RIGHT"),
    PREV("prev", "Предыдущий", "LEFT", "ctrl+alt+LEFT");

    /** Подпись на текущем языке: переводится при показе, а не один раз при запуске. */
    val label: String get() = tr(key)
}

/** WINDOW — работает, пока приложение в фокусе; GLOBAL — даже при свёрнутом окне. */
enum class HotkeyScope(val id: String) { WINDOW("win"), GLOBAL("global") }

/** Одна клавиша: код AWT (для окна) и код JNativeHook (для глобального перехвата). -1 — в этой области клавиши нет. */
class KeyDef(val id: String, val label: String, val vk: Int, val vc: Int)

object KeyTable {
    val all: List<KeyDef> = build()
    private val byId = all.associateBy { it.id }
    private val byVk = all.filter { it.vk >= 0 }.associateBy { it.vk }
    private val byVc = all.filter { it.vc >= 0 }.associateBy { it.vc }

    fun byId(id: String): KeyDef? = byId[id]
    fun byVk(vk: Int): KeyDef? = byVk[vk]
    fun byVc(vc: Int): KeyDef? = byVc[vc]

    private fun build(): List<KeyDef> {
        val list = ArrayList<KeyDef>()
        // Через рефлексию: если какой-то константы нет в библиотеке, клавиша просто пропускается
        fun field(cls: Class<*>, name: String?): Int =
            if (name == null) -1 else try { cls.getField(name).getInt(null) } catch (_: Throwable) { -1 }

        fun add(id: String, label: String, vkName: String?, vcName: String?) {
            val vk = field(AwtKeyEvent::class.java, vkName)
            val vc = field(NativeKeyEvent::class.java, vcName)
            if (vk >= 0 || vc >= 0) list += KeyDef(id, label, vk, vc)
        }
        for (c in 'A'..'Z') add("$c", "$c", "VK_$c", "VC_$c")
        for (d in 0..9) add("$d", "$d", "VK_$d", "VC_$d")
        for (n in 1..24) add("F$n", "F$n", "VK_F$n", "VC_F$n")
        add("SPACE", tr("Пробел"), "VK_SPACE", "VC_SPACE")
        add("TAB", "Tab", "VK_TAB", "VC_TAB")
        add("ENTER", "Enter", "VK_ENTER", "VC_ENTER")
        add("LEFT", "←", "VK_LEFT", "VC_LEFT")
        add("RIGHT", "→", "VK_RIGHT", "VC_RIGHT")
        add("UP", "↑", "VK_UP", "VC_UP")
        add("DOWN", "↓", "VK_DOWN", "VC_DOWN")
        add("HOME", "Home", "VK_HOME", "VC_HOME")
        add("END", "End", "VK_END", "VC_END")
        add("PAGE_UP", "PgUp", "VK_PAGE_UP", "VC_PAGE_UP")
        add("PAGE_DOWN", "PgDn", "VK_PAGE_DOWN", "VC_PAGE_DOWN")
        add("INSERT", "Insert", "VK_INSERT", "VC_INSERT")
        add("DELETE", "Delete", "VK_DELETE", "VC_DELETE")
        add("MINUS", "-", "VK_MINUS", "VC_MINUS")
        add("EQUALS", "=", "VK_EQUALS", "VC_EQUALS")
        add("COMMA", ",", "VK_COMMA", "VC_COMMA")
        add("PERIOD", ".", "VK_PERIOD", "VC_PERIOD")
        add("SLASH", "/", "VK_SLASH", "VC_SLASH")
        add("SEMICOLON", ";", "VK_SEMICOLON", "VC_SEMICOLON")
        add("QUOTE", "'", "VK_QUOTE", "VC_QUOTE")
        add("OPEN_BRACKET", "[", "VK_OPEN_BRACKET", "VC_OPEN_BRACKET")
        add("CLOSE_BRACKET", "]", "VK_CLOSE_BRACKET", "VC_CLOSE_BRACKET")
        add("BACK_SLASH", "\\", "VK_BACK_SLASH", "VC_BACK_SLASH")
        add("BACKQUOTE", "`", "VK_BACK_QUOTE", "VC_BACKQUOTE")
        add("PRINTSCREEN", "PrtSc", "VK_PRINTSCREEN", "VC_PRINTSCREEN")
        add("SCROLL_LOCK", "ScrollLock", "VK_SCROLL_LOCK", "VC_SCROLL_LOCK")
        add("PAUSE", "Pause", "VK_PAUSE", "VC_PAUSE")
        add("CONTEXT_MENU", "Menu", "VK_CONTEXT_MENU", "VC_CONTEXT_MENU")
        // цифровой блок: в окне работает, в «Везде» — нет (JNativeHook 2.2.2 не отличает его от основных клавиш)
        for (d in 0..9) add("NUMPAD$d", "Num $d", "VK_NUMPAD$d", null)
        add("NUM_ADD", "Num +", "VK_ADD", null)
        add("NUM_SUB", "Num -", "VK_SUBTRACT", null)
        add("NUM_MUL", "Num *", "VK_MULTIPLY", null)
        add("NUM_DIV", "Num /", "VK_DIVIDE", null)
        add("NUM_DEC", "Num .", "VK_DECIMAL", null)
        return list
    }
}

/** Сочетание: модификаторы + одна клавиша. В настройках хранится строкой вида «ctrl+alt+SPACE» или просто «F8». */
data class Chord(
    val ctrl: Boolean,
    val alt: Boolean,
    val shift: Boolean,
    val meta: Boolean,
    val key: KeyDef
) {
    fun serialize(): String = buildList {
        if (ctrl) add("ctrl")
        if (alt) add("alt")
        if (shift) add("shift")
        if (meta) add("meta")
        add(key.id)
    }.joinToString("+")

    fun label(): String = buildList {
        if (ctrl) add("Ctrl")
        if (alt) add("Alt")
        if (shift) add("Shift")
        if (meta) add(META_NAME)
        add(key.label)
    }.joinToString(" + ")

    /** Эти сочетания в полях ввода двигают курсор / выделяют текст — поле забирает их первым. */
    fun isTextEditing(): Boolean =
        (ctrl || meta) && !alt && key.id in TEXT_KEYS

    companion object {
        private val META_NAME =
            if ((System.getProperty("os.name") ?: "").lowercase().contains("mac")) "⌘" else "Win"
        private val TEXT_KEYS = setOf(
            "LEFT", "RIGHT", "UP", "DOWN", "HOME", "END", "DELETE",
            "A", "C", "V", "X", "Z", "Y"
        )

        fun parse(s: String): Chord? {
            if (s.isBlank()) return null
            val parts = s.split("+")
            val key = KeyTable.byId(parts.last()) ?: return null
            val mods = parts.dropLast(1).toSet()
            return Chord("ctrl" in mods, "alt" in mods, "shift" in mods, "meta" in mods, key)
        }
    }
}

/** Результат режима «нажмите сочетание» в настройках. */
sealed interface Capture {
    data object Cancel : Capture
    data object Clear : Capture
    data class Picked(val chord: Chord) : Capture
    /** Эту клавишу нельзя — назначение продолжается. */
    data class Bad(val reason: String) : Capture
}

/**
 * Горячие клавиши. Включены по умолчанию (переключатель в настройках).
 *
 * Каждому действию можно назначить два сочетания (любые клавиши, с модификаторами или без):
 *  - «в окне» — пока приложение в фокусе; ловится на уровне AWT, раньше любой кнопки и поля в окне;
 *  - «везде» — и при свёрнутом окне (глобальный перехват, JNativeHook).
 * Медиаклавиши клавиатуры (Play/Pause, Next, Previous) работают, пока функция включена.
 */
object Hotkeys {
    private var player: Player? = null
    private var store: LibraryStore? = null
    private var global: GlobalHotkeys? = null

    @Volatile private var windowMap: Map<Chord, HotkeyAction> = emptyMap()
    @Volatile private var globalMap: Map<Chord, HotkeyAction> = emptyMap()

    /** Когда глобальный перехват работает, медиаклавиши в окне не обрабатываем — иначе сработают дважды. */
    @Volatile var globalActive = false
        private set

    /** Общий выключатель: выключено — не работают никакие сочетания и медиаклавиши (назначать их можно). */
    @Volatile var enabled = false
        private set

    /** Почему не запустился глобальный перехват (для подсказки). */
    @Volatile var lastError: String? = null
        private set

    // ---- режим назначения ----
    @Volatile private var captureScope: HotkeyScope? = null
    @Volatile private var captureCb: ((Capture) -> Unit)? = null
    @Volatile private var captureEndedAt = 0L
    @Volatile private var swallowTypedUntil = 0L

    val capturing: Boolean get() = captureScope != null

    private val held = ConcurrentHashMap<Int, Long>()

    fun init(p: Player, s: LibraryStore) {
        player = p
        store = s
        reload()
        installDispatcher()
    }

    // ---------------- Настройка сочетаний ----------------

    fun chordFor(a: HotkeyAction, scope: HotkeyScope): Chord? {
        val raw = store?.hotkeyRaw("${a.id}.${scope.id}")
        val s = raw ?: if (scope == HotkeyScope.WINDOW) a.defWindow else a.defGlobal
        return Chord.parse(s)
    }

    /** Какое действие уже занимает это сочетание в этой области (кроме [except]). */
    fun conflict(chord: Chord, scope: HotkeyScope, except: HotkeyAction): HotkeyAction? =
        HotkeyAction.values().firstOrNull { it != except && chordFor(it, scope) == chord }

    fun setChord(a: HotkeyAction, scope: HotkeyScope, chord: Chord?) {
        store?.setHotkeyRaw("${a.id}.${scope.id}", chord?.serialize() ?: "")
        reload()
    }

    fun resetDefaults() {
        store?.clearHotkeys()
        reload()
    }

    private fun reload() {
        val w = HashMap<Chord, HotkeyAction>()
        val g = HashMap<Chord, HotkeyAction>()
        for (a in HotkeyAction.values()) {
            chordFor(a, HotkeyScope.WINDOW)?.let { w[it] = a }
            chordFor(a, HotkeyScope.GLOBAL)?.let { g[it] = a }
        }
        // сочетания «в окне» с Ctrl/Alt/Win и клавиши F1–F24 никому не мешают — работают и при свёрнутом окне
        for ((chord, action) in w) {
            val safe = chord.ctrl || chord.alt || chord.meta || Regex("F\\d+").matches(chord.key.id)
            if (safe && chord.key.vc >= 0 && !chord.isTextEditing()) g.putIfAbsent(chord, action)
        }
        windowMap = w
        globalMap = g
    }

    private fun run(a: HotkeyAction) {
        val p = player ?: return
        when (a) {
            HotkeyAction.PLAY_PAUSE -> p.togglePlayPause()
            HotkeyAction.NEXT -> p.seekToNextMediaItem()
            HotkeyAction.PREV -> p.seekToPreviousMediaItem()
        }
    }

    private var lastAction: HotkeyAction? = null
    private var lastGlobal = false
    private var lastAt = 0L

    /** Одно нажатие может прийти и из окна, и из глобального перехвата — выполняем один раз, в потоке интерфейса. */
    @Synchronized
    private fun fire(a: HotkeyAction, fromGlobal: Boolean) {
        val now = System.currentTimeMillis()
        if (a == lastAction && fromGlobal != lastGlobal && now - lastAt < 400) return
        lastAction = a
        lastGlobal = fromGlobal
        lastAt = now
        javax.swing.SwingUtilities.invokeLater { run(a) }
    }

    // ---------------- Режим назначения ----------------

    /** Ждёт следующее нажатие и отдаёт его в [cb] (в потоке интерфейса). Пока ждём, все остальные клавиши отключены. */
    fun beginCapture(scope: HotkeyScope, cb: (Capture) -> Unit) {
        captureCb = cb
        captureScope = scope
    }

    fun endCapture() {
        captureScope = null
        captureCb = null
    }

    private fun deliver(c: Capture) {
        val cb = captureCb
        if (c !is Capture.Bad) {
            captureEndedAt = System.currentTimeMillis()
            endCapture()
        }
        if (cb != null) javax.swing.SwingUtilities.invokeLater { cb(c) }
    }

    private fun offer(scope: HotkeyScope, chord: Chord) {
        when {
            scope == HotkeyScope.GLOBAL && chord.key.vc < 0 ->
                deliver(Capture.Bad(tr("Эту клавишу нельзя назначить на «Везде» — выберите другую")))
            scope == HotkeyScope.WINDOW && chord.key.vk < 0 ->
                deliver(Capture.Bad(tr("Эту клавишу нельзя назначить «В окне»")))
            else -> deliver(Capture.Picked(chord))
        }
    }

    // ---------------- Клавиши окна (AWT) ----------------

    /**
     * Ловим на уровне AWT: событие приходит сюда раньше, чем Compose решит, кому оно (кнопка, список, поле).
     * Поэтому Пробел, стрелки и любые другие клавиши не «съедаются» элементом в фокусе.
     */
    private fun installDispatcher() {
        val kfm = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        kfm.addKeyEventDispatcher(KeyEventDispatcher { e ->
            try { onAwtKey(e) } catch (_: Throwable) { false }
        })
        kfm.addPropertyChangeListener("activeWindow") { held.clear() }
    }

    private fun isRepeat(code: Int, now: Long): Boolean {
        val prev = held.put(code, now)
        return prev != null && now - prev < 1200
    }

    private fun onAwtKey(e: AwtKeyEvent): Boolean {
        val now = System.currentTimeMillis()
        when (e.id) {
            AwtKeyEvent.KEY_TYPED -> return now < swallowTypedUntil
            AwtKeyEvent.KEY_RELEASED -> { held.remove(e.keyCode); return false }
            AwtKeyEvent.KEY_PRESSED -> {}
            else -> return false
        }
        val code = e.keyCode
        UserActivity.touch()

        // --- идёт назначение ---
        val scope = captureScope
        if (scope != null) {
            when (code) {
                AwtKeyEvent.VK_ESCAPE -> deliver(Capture.Cancel)
                AwtKeyEvent.VK_BACK_SPACE -> deliver(Capture.Clear)
                AwtKeyEvent.VK_CONTROL, AwtKeyEvent.VK_ALT, AwtKeyEvent.VK_SHIFT, AwtKeyEvent.VK_META,
                AwtKeyEvent.VK_WINDOWS, AwtKeyEvent.VK_ALT_GRAPH, AwtKeyEvent.VK_CAPS_LOCK -> {} // ждём основную клавишу
                else -> {
                    val def = KeyTable.byVk(code)
                    if (def == null) deliver(Capture.Bad(tr("Эту клавишу нельзя")))
                    else offer(scope, Chord(e.isControlDown, e.isAltDown, e.isShiftDown, e.isMetaDown, def))
                }
            }
            held[code] = now
            swallowTypedUntil = now + 300
            return true
        }
        // только что назначили: хвост того же нажатия (повторы) не должен ничего запускать
        if (now - captureEndedAt < 300) { swallowTypedUntil = now + 300; return true }

        // --- обычная работа ---
        if (!enabled) return false
        val def = KeyTable.byVk(code) ?: return false
        val chord = Chord(e.isControlDown, e.isAltDown, e.isShiftDown, e.isMetaDown, def)
        val action = windowMap[chord] ?: return false
        // в текстовом поле буквы/пробел и «текстовые» сочетания (Ctrl+←, Ctrl+C…) принадлежат полю
        if (TextFocus.active && (!(chord.ctrl || chord.alt || chord.meta) || chord.isTextEditing())) return false

        swallowTypedUntil = now + 300
        if (isRepeat(code, now)) return true // удержание: действие один раз
        // выполняем сами, даже если сочетание есть и на «Везде»: глобальный перехват мог его не получить
        fire(action, fromGlobal = false)
        return true
    }

    // ---------------- Медиаклавиши в окне ----------------

    /** Вызывается после элементов окна: только медиаклавиши (остальное ловит AWT-перехват выше). */
    fun onKey(e: KeyEvent): Boolean {
        val p = player ?: return false
        if (!enabled || capturing || globalActive || e.type != KeyEventType.KeyDown) return false
        return when (e.key) {
            Key.MediaPlayPause -> { p.togglePlayPause(); true }
            Key.MediaPlay -> { p.play(); true }
            Key.MediaPause -> { p.pause(); true }
            Key.MediaNext -> { p.seekToNextMediaItem(); true }
            Key.MediaPrevious -> { p.seekToPreviousMediaItem(); true }
            else -> false
        }
    }

    // ---------------- Глобальные клавиши ----------------

    /** Событие от глобального перехвата (поток JNativeHook). */
    internal fun onNativeKey(code: Int, modifiers: Int) {
        val scope = captureScope
        if (scope != null) {
            if (scope == HotkeyScope.GLOBAL) nativeCapture(code, modifiers)
            return
        }
        if (!enabled) return
        val p = player ?: return
        // печатаем в поле нашего окна: «голые» и «текстовые» сочетания глобального перехвата тоже молчат
        val typing = TextFocus.active && KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null
        when (code) {
            NativeKeyEvent.VC_MEDIA_PLAY -> p.togglePlayPause()
            NativeKeyEvent.VC_MEDIA_NEXT -> p.seekToNextMediaItem()
            NativeKeyEvent.VC_MEDIA_PREVIOUS -> p.seekToPreviousMediaItem()
            else -> {
                val def = KeyTable.byVc(code) ?: return
                val chord = nativeChord(def, modifiers)
                if (typing && (!(chord.ctrl || chord.alt || chord.meta) || chord.isTextEditing())) return
                globalMap[chord]?.let { fire(it, fromGlobal = true) }
            }
        }
    }

    private fun nativeChord(def: KeyDef, m: Int) = Chord(
        ctrl = (m and NativeInputEvent.CTRL_MASK) != 0,
        alt = (m and NativeInputEvent.ALT_MASK) != 0,
        shift = (m and NativeInputEvent.SHIFT_MASK) != 0,
        meta = (m and NativeInputEvent.META_MASK) != 0,
        key = def
    )

    /** Назначение «Везде»: тут видна и клавиша Win, и всё, что система не отдаёт окну. */
    private fun nativeCapture(code: Int, m: Int) {
        when (code) {
            NativeKeyEvent.VC_ESCAPE -> deliver(Capture.Cancel)
            NativeKeyEvent.VC_BACKSPACE -> deliver(Capture.Clear)
            NativeKeyEvent.VC_SHIFT, NativeKeyEvent.VC_CONTROL,
            NativeKeyEvent.VC_ALT, NativeKeyEvent.VC_META -> {}
            else -> {
                val def = KeyTable.byVc(code)
                if (def == null) deliver(Capture.Bad(tr("Эту клавишу нельзя")))
                else offer(HotkeyScope.GLOBAL, nativeChord(def, m))
            }
        }
    }

    /** Включает/выключает горячие клавиши целиком. false — глобальный перехват не запустился (Wayland, нет прав на macOS). */
    fun setGlobal(on: Boolean): Boolean {
        enabled = on
        if (!on) {
            global?.stop()
            global = null
            globalActive = false
            lastError = null
            return true
        }
        if (global == null) global = GlobalHotkeys()
        val g = global!!
        globalActive = g.start()
        lastError = if (globalActive) null else g.error
        return globalActive
    }
}

/**
 * Глобальный перехват работает ВСЕГДА, пока горячие клавиши включены, — и для назначения «Везде»
 * (чтобы поймать Win и клавиши, которые окно не видит), и для самих сочетаний.
 */
private class GlobalHotkeys : NativeKeyListener {
    private var started = false
    @Volatile var error: String? = null
    private val pressed = ConcurrentHashMap<Int, Long>()

    fun start(): Boolean {
        if (started) return true
        return try {
            Logger.getLogger("com.github.kwhat.jnativehook").apply {
                level = Level.OFF
                useParentHandlers = false
            }
            if (!GlobalScreen.isNativeHookRegistered()) GlobalScreen.registerNativeHook()
            GlobalScreen.addNativeKeyListener(this)
            started = true
            error = null
            true
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            false
        }
    }

    fun stop() {
        if (!started) return
        try {
            GlobalScreen.removeNativeKeyListener(this)
            GlobalScreen.unregisterNativeHook()
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in Hotkeys.stop", loggedError) }
        started = false
        pressed.clear()
    }

    override fun nativeKeyReleased(e: NativeKeyEvent) {
        pressed.remove(e.keyCode)
    }

    override fun nativeKeyPressed(e: NativeKeyEvent) {
        val now = System.currentTimeMillis()
        // при удержании система шлёт повторы — реагируем на первое нажатие
        // (запись старше 5 с считаем «залипшей»: отпускание могло потеряться, например при Win+L)
        val prev = pressed.put(e.keyCode, now)
        if (prev != null && now - prev < 5000) return
        try {
            Hotkeys.onNativeKey(e.keyCode, e.modifiers)
        } catch (loggedError: Throwable) { AppLog.error("Caught exception in Hotkeys.nativeKeyPressed", loggedError) }
    }
}
