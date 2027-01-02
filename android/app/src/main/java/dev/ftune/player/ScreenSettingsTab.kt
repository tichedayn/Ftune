@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/** Вкладка «Настройки». */
@Composable
internal fun ColumnScope.ScreenSettingsTab(s: ScreenState) {
    with(s) {
        val dark = s.dark
        val onToggleTheme = s.onToggleTheme
        val theme = s.theme
        val onSetTheme = s.onSetTheme
        val dynamicThemes = s.dynamicThemes
        val onSetDynamicThemes = s.onSetDynamicThemes
        val totalBytes = s.totalBytes

        // ========================= Вкладка «Настройки» =========================
        SettingsTab(
            modifier = Modifier.weight(1f),
            dark = dark,
            onToggleTheme = onToggleTheme,
            theme = theme,
            onSetTheme = onSetTheme,
            dynamicThemes = dynamicThemes,
            onSetDynamicThemes = onSetDynamicThemes,
            copyToMusic = copyToMusic,
            onCopyToMusic = {
                copyToMusic = it
                store.copyToMusic = it
            },
            language = currentAppLanguage(),
            onSetLanguage = {
                store.language = it
                setAppLanguage(it)
            },
            onAddTracks = addOwnTracks,
            trackCount = tracks.size,
            totalBytes = totalBytes,
            markedCount = downloaded.size,
            exporting = exportBusy,
            exportMessage = exportMsg,
            onExport = launchExport,
            onImportZip = {
                zipImportLauncher.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                )
            },
            onImportFile = {
                importFileLauncher.launch(
                    arrayOf("text/*", "application/json", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "application/octet-stream")
                )
            },
            importMessage = importMsg,
            onLeaveTransfer = {
                if (!s.exportBusy) s.exportMsg = null
                if (s.importMsg != tr("Импорт…")) s.importMsg = null
            },
            onClearMarks = {
                store.clearMarks()
                downloaded = emptySet()
            },
            historyCount = history.size,
            onClearHistory = {
                store.clearHistory()
                history = store.history()
            },
            onResetAll = resetAll
        )
    }
}
