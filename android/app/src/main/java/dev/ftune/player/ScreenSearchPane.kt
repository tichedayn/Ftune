@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.ftune.player.importer.PlaylistExtractor

/** Содержимое поиска: используется и во вкладке «Поиск», и в выдвижном окне. */
@Composable
internal fun ScreenSearchPane(s: ScreenState, paneModifier: Modifier) {
    with(s) {
        val listState = s.listState
        val isLink = s.isLink
        val busy = s.busy
        val pendingSel = s.pendingSel

        LazyColumn(
            paneModifier.dragSelect(
                state = listState,
                orderedIds = { results.map { it.url }.filter { it !in downloaded } },
                keyToId = { k -> (k as? String)?.takeIf { it.startsWith("r_") }?.removePrefix("r_") },
                selection = { selected },
                onSelection = { selected = it }
            ),
            state = listState,
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            showSuggestions = true
                        },
                        label = { Text(tr("Название песни или ссылка")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (url.isNotBlank() && !busy) action()
                        }),
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (url.isNotEmpty()) {
                                    IconButton(onClick = {
                                        url = ""
                                        suggestions = emptyList()
                                    }) { Icon(Icons.Rounded.Close, tr("Очистить")) }
                                }
                                IconButton(
                                    enabled = url.isNotBlank() && !busy,
                                    onClick = action
                                ) {
                                    Icon(
                                        if (isLink) Icons.Rounded.Download else Icons.Rounded.Search,
                                        if (isLink) tr("Скачать") else tr("Найти")
                                    )
                                }
                            }
                        }
                    )

                    if (!isLink) {
                        SearchKindSelector(
                            selected = kind,
                            onSelected = { nextKind ->
                                kind = nextKind
                                if (url.isNotBlank() && !busy) runSearch(url.trim(), nextKind)
                            }
                        )
                    }

                    if (url.isBlank() && results.isEmpty() && importedPlaylist.isEmpty() && !searching && searchHistory.isNotEmpty()) {
                        SearchHistoryBlock(
                            items = searchHistory,
                            onPick = { q ->
                                url = q
                                if (!busy) runSearch(q, kind)
                            },
                            onClear = {
                                store.clearSearchHistory()
                                searchHistory = emptyList()
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    if (PlaylistExtractor.supports(url)) {
                        OutlinedButton(
                            onClick = importPlaylist,
                            enabled = url.isNotBlank() && !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Download, null)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Импортировать плейлист"))
                        }
                    }
                    if (searching) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (searchEmpty && !searching && url.isNotBlank()) {
                        Text(
                            tr("Ничего не найдено"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            // Подсказки при наборе
            if (showSuggestions && !isLink && !searching && suggestions.isNotEmpty()) {
                items(suggestions, key = { "s_$it" }) { s ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !busy) {
                                url = s
                                runSearch(s, kind)
                            }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (importedPlaylist.isNotEmpty()) {
                item(key = "playlist_banner") {
                    Text(
                        tr("Импорт → ") + (importTarget?.let { tr("плейлист «{0}»", it) } ?: tr("библиотека")) +
                                tr(". Выберите треки и нажмите «Скачать»."),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                }
                item {
                    val selectable = importedPlaylist.map { it.sourceUrl }.filter { it !in downloaded }
                    val allSel = selectable.isNotEmpty() && selectable.all { it in selected }
                    val doneN = importedPlaylist.count { it.sourceUrl in downloaded }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("Плейлист · {0}", importedPlaylist.size) +
                                    (if (doneN > 0) tr(" (скачано {0})", doneN) else ""),
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            enabled = selectable.isNotEmpty(),
                            onClick = {
                                selected = if (allSel) selected - selectable.toSet()
                                else selected + selectable
                            }
                        ) { Text(if (allSel) tr("Снять") else tr("Выбрать все")) }
                    }
                }

                items(
                    importedPlaylist.indices.toList(),
                    key = { "playlist_$it" }
                ) { index ->
                    val track = importedPlaylist[index]
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusSlot(
                                status = statusOf(track.sourceUrl),
                                selected = track.sourceUrl in selected,
                                onToggle = { toggleSel(track.sourceUrl) },
                                enabled = true
                            )
                            Spacer(Modifier.width(4.dp))
                            AsyncImage(
                                model = track.artworkUrl,
                                contentDescription = null,
                                modifier = Modifier.size(52.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    track.artist,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (statusOf(track.sourceUrl) != RowStatus.DONE) {
                                TextButton(
                                    enabled = !busy,
                                    onClick = { findPlaylistAudio(index) }
                                ) { Text(tr("Найти аудио")) }
                            }
                        }
                        if (statusOf(track.sourceUrl) != RowStatus.DONE) playlistMatches[index]?.forEach { candidate ->
                            ResultRow(
                                f = candidate,
                                enabled = !busy,
                                onClick = {
                                    enqueue(
                                        listOf(
                                            BatchItem(
                                                track.sourceUrl, track.title, track.artist,
                                                candidate, track, playlistFor(track.sourceUrl)
                                            )
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }

            if (results.isNotEmpty()) {
                if (importKeys.isNotEmpty() && results.any { it.url in importKeys }) {
                    item(key = "import_banner") {
                        Text(
                            tr("Импорт → ") + (importTarget?.let { tr("плейлист «{0}»", it) } ?: tr("библиотека")) +
                                    tr(". Выберите треки и нажмите «Скачать»."),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                }
                item {
                    val selectable = results.map { it.url }.filter { it !in downloaded }
                    val allSel = selectable.isNotEmpty() && selectable.all { it in selected }
                    val doneN = results.count { it.url in downloaded }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("Результаты · {0}", results.size) +
                                    (if (doneN > 0) tr(" (скачано {0})", doneN) else ""),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                enabled = selectable.isNotEmpty(),
                                onClick = {
                                    selected = if (allSel) selected - selectable.toSet()
                                    else selected + selectable
                                }
                            ) { Text(if (allSel) tr("Снять") else tr("Выбрать все")) }
                            IconButton(onClick = {
                                selected = selected - results.map { it.url }.toSet()
                                results = emptyList()
                                nextPage = null
                            }) {
                                Icon(Icons.Rounded.Close, tr("Закрыть"))
                            }
                        }
                    }
                }
                items(results.distinctBy { it.url }, key = { "r_" + it.url }) { f ->
                    val st = statusOf(f.url)
                    ResultRow(
                        f = f,
                        enabled = true,
                        status = st,
                        selected = f.url in selected,
                        onToggle = { toggleSel(f.url) },
                        onDownload = { downloadResult(f) },
                        onClick = {
                            if (pendingSel > 0) {
                                if (st != RowStatus.DONE) toggleSel(f.url)
                            } else downloadResult(f)
                        }
                    )
                }
                if (nextPage != null) {
                    item(key = "more") {
                        Box(
                            Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = loadMore) { Text(tr("Показать ещё")) }
                            }
                        }
                    }
                }
            }
        }
    }
}
