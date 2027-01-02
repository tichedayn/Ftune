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
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi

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
            language = appLanguage,
            onSetLanguage = { appLanguage = it; store.language = it; setAppLanguage(it) },
            customFrame = customFrameOn,
            onCustomFrame = {
                customFrameOn = it
                store.customFrame = it
                Toaster.show(tr("Перезапустите приложение, чтобы применить"))
            },
            trayOnClose = trayOnClose,
            onTrayOnClose = {
                trayOnClose = it
                store.trayOnClose = it
            },
            copyToMusic = copyToMusic,
            onCopyToMusic = {
                copyToMusic = it
                store.copyToMusic = it
            },
            pulseEnabled = pulseOn,
            onPulseEnabled = {
                pulseOn = it
                store.pulseEnabled = it
                Pulse.enabled = it
            },
            pulseStrength = Pulse.strength,
            onPulseStrength = { Pulse.strength = it },
            onPulseStrengthDone = { store.pulseStrength = Pulse.strength },
            pulseSensitivity = Pulse.sensitivity,
            onPulseSensitivity = { Pulse.sensitivity = it },
            onPulseSensitivityDone = { store.pulseSensitivity = Pulse.sensitivity },
            pulseVocal = Pulse.vocal,
            onPulseVocal = {
                Pulse.vocal = it
                store.pulseVocal = it
            },
            coverBounce = Pulse.bounce,
            onCoverBounce = {
                Pulse.bounce = it
                store.coverBounce = it
            },
            globalHotkeys = globalKeys,
            onGlobalHotkeys = {
                store.globalHotkeys = it
                val ok = Hotkeys.setGlobal(it)
                globalKeys = it
                if (it && !ok) Toaster.show(tr("«Везде» не запустилось: {0}. «В окне» работает", Hotkeys.lastError ?: tr("нет прав / Wayland")))
            },
            onAddTracks = addOwnTracks,
            trackCount = tracks.size,
            totalBytes = totalBytes,
            markedCount = downloaded.size,
            exporting = exportBusy,
            exportMessage = exportMsg,
            onExport = launchExport,
            onImportZip = pickZipImport,
            onImportFile = pickImportFile,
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
