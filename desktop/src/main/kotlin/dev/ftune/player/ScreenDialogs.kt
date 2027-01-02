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
import dev.ftune.player.importer.PlaylistExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi

/** Диалоги поверх экрана. */
@Composable
internal fun ScreenDialogs(s: ScreenState) {
    with(s) {
        if (importDialog) {
            ImportCollectionDialog(
                url = importUrl,
                importing = importing,
                onUrlChange = { importUrl = it },
                onPickFile = { pickImportFile() },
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
                trackTextModifier = Modifier.trackTextFocus()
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

        editTarget?.let { t ->
            EditTrackDialog(
                track = t,
                isCurrent = t.file.absolutePath == currentId,
                onDismiss = { editTarget = null },
                onSave = { title, artist, cover ->
                    val oldPath = t.file.absolutePath
                    val newBase = sanitizeTrackName(title)
                    scope.launch {
                        // на Windows открытый плеером файл не переименовать: на миг отпускаем его
                        val release = newBase != t.title && player.currentMediaItem?.mediaId == oldPath
                        val position = player.currentPosition
                        val wasPlaying = player.isPlaying
                        if (release) withContext(Dispatchers.IO) { player.releaseFiles(listOf(t.file)) }
                        var fresh: Track? = null
                        val err = withContext(Dispatchers.IO) {
                            applyTrackEdit(dir, store, t, title, artist) ?: try {
                                cover?.let { saveCoverAsJpeg(it, coverFile(dir, newBase)) }
                                null
                            } catch (e: Exception) { e.message ?: e.toString() }
                        }
                        withContext(Dispatchers.IO) {
                            val all = loadTracks(dir)
                            fresh = all.firstOrNull { it.title == newBase && it.file.extension == t.file.extension && (err == null || !t.file.exists()) }
                        }
                        fresh?.let { queue.replace(oldPath, it.toItem()) }
                        if (release) {
                            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                            player.restore(items, player.currentMediaItemIndex, position)
                            if (wasPlaying) player.play()
                        }
                        if (err == null) {
                            moveLyrics(java.io.File(System.getProperty("user.home"), ".ftune/lyrics4"), t.artist, t.title, artist.trim(), newBase)
                            editTarget = null
                        }
                        refreshLibrary()
                        Toaster.show(err ?: tr("Изменения сохранены"))
                    }
                }
            )
        }

        toDelete?.let { t ->
            DeleteTrackDialog(
                title = t.title,
                onDismiss = { toDelete = null },
                onDelete = {
                    deleteTracks(listOf(t))
                    toDelete = null
                }
            )
        }

        if (confirmDeleteSel) {
            val victims = tracks.filter { it.file.absolutePath in libSel }
            DeleteTracksDialog(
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
            AddToPlaylistDialog(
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
                    groups = store.groups()
                    groupCovers = store.groupCovers()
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
                    groups = store.groups()
                    groupCovers = store.groupCovers()
                    activeGroup = null
                    deleteGroupDialog = false
                }
            )
        }
    }
}
