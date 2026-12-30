@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.ftune.player.importer.PlaylistExtractor

/** Диалоги поверх экрана. */
@Composable
internal fun ScreenDialogs(s: ScreenState) {
    with(s) {
        val pendingSel = s.pendingSel

        if (searchSheet) {
            SearchSheet(
                onDismiss = {
                    searchSheet = false
                    resetSearch()
                },
                onExpand = {
                    searchSheet = false
                    tab = 2
                },
                footer = {
                    if (pendingSel > 0) {
                        SelectionBar(
                            count = pendingSel,
                            onDownload = startBatch,
                            onClear = { selected = emptySet() }
                        )
                    }
                }
            ) {
                if (importing || info != null || error != null) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
                        if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                        info?.let { DismissibleMessage(it, MaterialTheme.colorScheme.primary, { info = null }) }
                        error?.let { DismissibleMessage(it, MaterialTheme.colorScheme.error, { error = null }) }
                    }
                }
                ScreenSearchPane(s, Modifier.weight(1f))
            }
        }

        if (importDialog) {
            ImportCollectionDialog(
                url = importUrl,
                importing = importing,
                onUrlChange = { importUrl = it },
                onPickFile = { importFileLauncher.launch(arrayOf("text/*", "application/json", "audio/x-mpegurl", "application/vnd.apple.mpegurl")) },
                onImport = { u ->
                    destCallback = { target ->
                        scope.launch {
                            importing = true
                            error = null
                            try {
                                if (PlaylistExtractor.supports(u)) {
                                    val tracksY = withContext(Dispatchers.IO) { playlistManager.importPlaylist(u) }
                                    results = emptyList()
                                    importedPlaylist = tracksY
                                    playlistMatches = emptyMap()
                                    importTarget = target
                                    importKeys = tracksY.map { it.sourceUrl }.toSet()
                                    nextPage = null
                                    searchedQuery = ""
                                } else {
                                    val imported = withContext(Dispatchers.IO) { CollectionImporter.importUrl(u) }
                                    if (imported.isEmpty()) error = tr("По ссылке не найдено треков")
                                    results = imported
                                    importTarget = target
                                    importKeys = imported.map { it.url }.toSet()
                                    importedPlaylist = emptyList()
                                    nextPage = null
                                    searchedQuery = ""
                                }
                                openSearch()
                                importUrl = ""
                                importDialog = false
                            } catch (e: Exception) {
                                AppLog.error("Failed to import collection URL $u", e)
                                error = e.message ?: e.toString()
                            } finally {
                                importing = false
                            }
                        }
                    }
                },
                onDismiss = { importDialog = false },
                trackTextModifier = Modifier
            )
        }

        destCallback?.let { cb ->
            ImportDestinationDialog(
                playlists = groups.keys.toList(),
                onChoose = { target ->
                    destCallback = null
                    cb(target)
                },
                onDismiss = { destCallback = null }
            )
        }

        toDelete?.let { track ->
            DeleteTrackConfirmationDialog(
                title = track.title,
                onDismiss = { toDelete = null },
                onDelete = {
                    deleteTracks(listOf(track))
                    toDelete = null
                }
            )
        }

        editTarget?.let { t ->
            EditTrackDialog(
                track = t,
                isCurrent = t.file.absolutePath == currentId,
                onDismiss = { editTarget = null },
                onSave = { title, artist ->
                    // при переименовании трек нельзя оставлять в очереди под старым путём
                    if (sanitizeTrackName(title) != t.title) queue.remove(t.file.absolutePath)
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { applyTrackEdit(dir, store, t, title, artist) }
                        if (err != null) {
                            android.widget.Toast.makeText(ctx, err, android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            moveLyrics(java.io.File(ctx.filesDir, "lyrics4"), t.artist, t.title, artist.trim(), sanitizeTrackName(title))
                            refreshLibrary()
                            editTarget = null
                            android.widget.Toast.makeText(ctx, tr("Изменения сохранены"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }

        if (confirmDeleteSel) {
            val victims = tracks.filter { it.file.absolutePath in libSel }
            DeleteTracksConfirmationDialog(
                count = victims.size,
                onDismiss = { confirmDeleteSel = false },
                onDelete = {
                    deleteTracks(victims)
                    libSel = emptySet()
                    confirmDeleteSel = false
                }
            )
        }

        if (groupTargets.isNotEmpty()) {
            val finish = {
                groupTargets = emptyList()
                libSel = emptySet()
                groups = store.groups()
            }
            AddTracksToPlaylistDialog(
                trackCount = groupTargets.size,
                playlists = groups.mapValues { it.value.size },
                newPlaylistName = newGroupName,
                onNameChange = { newGroupName = it },
                onAddToPlaylist = { name ->
                    store.addToGroup(name, groupTargets)
                    finish()
                },
                onCreatePlaylist = { name ->
                    store.addToGroup(name, groupTargets)
                    activeGroup = name
                    finish()
                },
                onDismiss = { groupTargets = emptyList() }
            )
        }

        if (renameGroupDialog) {
            RenamePlaylistDialog(
                oldName = activeGroup,
                name = renameText,
                onNameChange = { renameText = it },
                onDismiss = { renameGroupDialog = false },
                onRename = { oldName, newName ->
                    store.renameGroup(oldName, newName)
                    groupCovers = store.groupCovers()
                    groups = store.groups()
                    activeGroup = newName
                }
            )
        }

        if (deleteGroupDialog) {
            DeletePlaylistDialog(
                name = activeGroup,
                onDismiss = { deleteGroupDialog = false },
                onDelete = {
                    activeGroup?.let(store::deleteGroup)
                    groupCovers = store.groupCovers()
                    groups = store.groups()
                    activeGroup = null
                    deleteGroupDialog = false
                }
            )
        }
    }
}
