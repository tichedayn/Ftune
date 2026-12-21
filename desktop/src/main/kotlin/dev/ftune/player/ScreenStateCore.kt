@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistTrack
import kotlinx.coroutines.Job
import org.schabi.newpipe.extractor.Page
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

/**
 * Состояние и логика экрана. Раньше всё это лежало локальными переменными внутри одной функции Screen();
 * теперь живёт в цепочке классов (по одной теме на файл), а части интерфейса получают его параметром.
 */
internal abstract class ScreenStateCore(
    val dir: File,
    val store: LibraryStore,
    val player: Player,
    val scope: kotlinx.coroutines.CoroutineScope
) {
    // ---- параметры Screen (обновляются при каждой рекомпозиции; состояние Compose, чтобы читающие их части перерисовывались) ----
    var dark by mutableStateOf<Boolean>(false)
    var onToggleTheme by mutableStateOf<() -> Unit>({})
    var onSetDark by mutableStateOf<(Boolean) -> Unit>({})
    var theme by mutableStateOf<String>("classic")
    var onSetTheme by mutableStateOf<(String) -> Unit>({})
    var dynamicThemes by mutableStateOf<Boolean>(false)
    var onSetDynamicThemes by mutableStateOf<(Boolean) -> Unit>({})
    var sharedUrl by mutableStateOf<String?>(null)
    var onSharedConsumed by mutableStateOf<() -> Unit>({})
    var topInset by mutableStateOf<Dp>(0.dp)
    var onPlayerExpanded by mutableStateOf<(Boolean) -> Unit>({})
    var titleBar by mutableStateOf<@Composable (transparent: Boolean, center: @Composable () -> Unit) -> Unit>({ _, _ -> })
    // ---- значения, которые берутся из композиции ----
    var systemDark: Boolean = false
    lateinit var focusManager: androidx.compose.ui.focus.FocusManager
    lateinit var listState: androidx.compose.foundation.lazy.LazyListState

    var appLanguage by mutableStateOf(store.language)
    var url by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var tracks by mutableStateOf(loadTracks(dir))
    var copyToMusic by mutableStateOf(store.copyToMusic)
    var downloaded by mutableStateOf(store.downloadedKeys())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var exportBusy by mutableStateOf(false)
    var exportMsg by mutableStateOf<String?>(null)
    var importMsg by mutableStateOf<String?>(null)

    // «группы» в коде — это плейлисты в интерфейсе
    var groups by mutableStateOf(store.groups())
    var groupCovers by mutableStateOf(store.groupCovers())
    var activeGroup by mutableStateOf<String?>(null)
    var libSel by mutableStateOf<Set<String>>(emptySet())
    var libQuery by mutableStateOf("")
    var libSort by mutableStateOf(LibSort.fromId(store.librarySort))
    var history by mutableStateOf(store.history())
    var editTarget by mutableStateOf<Track?>(null)
    var groupTargets by mutableStateOf<List<String>>(emptyList())
    var newGroupName by mutableStateOf("")
    var confirmDeleteSel by mutableStateOf(false)
    var renameGroupDialog by mutableStateOf(false)
    var renameText by mutableStateOf("")
    var deleteGroupDialog by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    val morph = PlayerMorph()
    val volume = VolumeState(player, store)
    var toDelete by mutableStateOf<Track?>(null)
    var results by mutableStateOf<List<Found>>(emptyList())
    var searching by mutableStateOf(false)

    // 0 — Главная, 1 — Библиотека, 2 — Поиск, 3 — Настройки, 4 — История
    var tab by mutableIntStateOf(0)

    // Открыт плейлист / «Вся библиотека» с главной (всё в одной вкладке «Главная») и ключ его карточки
    var homeOpen by mutableStateOf(false)
    var homeKey by mutableStateOf(SharedNav.ALL)
    val libraryShown by derivedStateOf { tab == 1 || (tab == 0 && homeOpen) }
    var kind by mutableStateOf(SearchKind.MUSIC)
    var nextPage by mutableStateOf<Page?>(null)
    var loadingMore by mutableStateOf(false)
    var searchedQuery by mutableStateOf("")
    var searchedKind by mutableStateOf(SearchKind.MUSIC)
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var showSuggestions by mutableStateOf(false)
    var searchHistory by mutableStateOf(store.searchHistory())
    var pinned by mutableStateOf(store.pinned())
    var info by mutableStateOf<String?>(null)
    var importedPlaylist by mutableStateOf<List<PlaylistTrack>>(emptyList())

    var playlistMatches by mutableStateOf<Map<Int, List<Found>>>(emptyMap())

    val playlistManager = PlaylistImportManager()
    var importDialog by mutableStateOf(false)
    var importUrl by mutableStateOf("")
    var importing by mutableStateOf(false)


    // Загрузки: очередь, статусы, ошибки (показываются на главном экране)
    var dl by mutableStateOf<List<DlEntry>>(emptyList())
    var activeProgress by mutableFloatStateOf(0f)
    var worker by mutableStateOf<Job?>(null)
    var nextDlId by mutableLongStateOf(1L)
    var dlOpen by mutableStateOf(false)

    // Выдвижное окно поиска поверх текущего раздела (сама вкладка «Поиск» остаётся как была)
    var searchSheet by mutableStateOf(false)
    var sheetBounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)

    // Из любой вкладки, кроме самого «Поиска», поиск открывается шторкой и не переносит на другую вкладку
    val openSearch: () -> Unit = { if (tab != 2) { dlOpen = false; searchSheet = true } }
    var searchOpen by mutableStateOf(false)

    // Во вкладке «Поиск» поле запроса — в самой странице (как в «Библиотеке»), его надо сфокусировать
    var searchFocusPending by mutableStateOf(false)
    val pageSearchFocus = androidx.compose.ui.focus.FocusRequester()
    var searchGen by mutableIntStateOf(0) // меняется при очистке: поздние ответы старого поиска отбрасываются
    var searchBounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var cardBounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var dlButtonBounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var lastDlActivity by mutableLongStateOf(0L)
    var dlClock by mutableLongStateOf(0L)

    // Куда импортируем: null — в библиотеку, иначе имя плейлиста
    var importTarget by mutableStateOf<String?>(null)
    var importKeys by mutableStateOf<Set<String>>(emptySet())
    var destCallback by mutableStateOf<((String?) -> Unit)?>(null)


    // Воспроизведение
    var shuffle by mutableStateOf(store.shuffle)
    var trayOnClose by mutableStateOf(store.trayOnClose)
    var globalKeys by mutableStateOf(store.globalHotkeys)
    var pulseOn by mutableStateOf(store.pulseEnabled)
    var customFrameOn by mutableStateOf(store.customFrame)
    var repeatMode by mutableIntStateOf(store.repeatMode)
    var playingFrom by mutableStateOf<String?>(store.lastSource)
    val queue: QueueManager = QueueManager(player)
}
