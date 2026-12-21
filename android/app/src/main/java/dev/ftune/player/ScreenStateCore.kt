@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.Player
import kotlinx.coroutines.Job
import org.schabi.newpipe.extractor.Page
import java.io.File
import dev.ftune.player.importer.PlaylistTrack
import dev.ftune.player.importer.PlaylistImportManager

/**
 * Состояние и логика экрана. Раньше всё это лежало локальными переменными внутри одной функции Screen();
 * теперь живёт в цепочке классов (по одной теме на файл), а части интерфейса получают его параметром.
 */
internal abstract class ScreenStateCore(
    val ctx: android.content.Context,
    val dir: File,
    val store: LibraryStore,
    val player: Player,
    val scope: kotlinx.coroutines.CoroutineScope,
    val saved: ScreenSaved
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
    var resumeTick by mutableStateOf<Int>(0)
    // ---- значения, которые берутся из композиции ----
    var systemDark: Boolean = false
    lateinit var listState: androidx.compose.foundation.lazy.LazyListState
    lateinit var libListState: androidx.compose.foundation.lazy.LazyListState
    lateinit var pickCoverLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?>
    lateinit var addOwnLauncher: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, List<android.net.Uri>>
    lateinit var importFileLauncher: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, android.net.Uri?>
    lateinit var zipLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?>
    lateinit var jsonLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?>
    lateinit var csvLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?>
    lateinit var zipImportLauncher: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, android.net.Uri?>

    var url by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    // пустая выдача поиска: показывается только в самом поиске, а не в общей строке статуса
    var searchEmpty by mutableStateOf(false)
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
    var activeGroup by saved.activeGroup
    var libSel by mutableStateOf<Set<String>>(emptySet())
    var libQuery by saved.libQuery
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
    var toDelete by mutableStateOf<Track?>(null)
    var results by mutableStateOf<List<Found>>(emptyList())
    var searching by mutableStateOf(false)

    // 0 — Главная, 1 — Библиотека, 2 — Поиск, 3 — Настройки, 4 — История
    var tab by saved.tab

    // Открыт плейлист / «Вся библиотека» с главной (всё в одной вкладке «Главная») и ключ его карточки
    var homeOpen by saved.homeOpen
    var homeKey by saved.homeKey
    var kind by saved.kind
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
    val openSearch: () -> Unit = { if (tab != 2) searchSheet = true }
    var lastDlActivity by mutableLongStateOf(0L)
    var dlClock by mutableLongStateOf(0L)

    // Куда импортируем: null — в библиотеку, иначе имя плейлиста
    var importTarget by mutableStateOf<String?>(null)
    var importKeys by mutableStateOf<Set<String>>(emptySet())
    var destCallback by mutableStateOf<((String?) -> Unit)?>(null)


    // Воспроизведение
    var shuffle by mutableStateOf(store.shuffle)
    var repeatMode by mutableIntStateOf(store.repeatMode)
    var playingFrom by mutableStateOf<String?>(store.lastSource)
    val queue: QueueManager = QueueManager(player)
}
