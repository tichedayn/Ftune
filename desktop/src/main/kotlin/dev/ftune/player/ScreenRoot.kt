@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset

/** Корневая разметка экрана: рейка, карточка с вкладками, плеер, шторки и полоса заголовка. */
@Composable
internal fun ScreenRoot(s: ScreenState) {
    with(s) {
        val topInset = s.topInset
        val focusManager = s.focusManager
        val current = s.current
        val pendingSel = s.pendingSel

        val dropColor = MaterialTheme.colorScheme.primary

        Box(
            morph.hostModifier.fillMaxSize()
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { it.dragData() is DragData.FilesList },
                    target = dropTarget
                )
                .drawWithContent {
                    drawContent()
                    if (dropActive) {
                        drawRect(dropColor.copy(alpha = 0.12f))
                        inset(2.dp.toPx()) { drawRect(dropColor, style = Stroke(width = 4.dp.toPx())) }
                    }
                }
                .pointerInput(Unit) {
                // Поиск сворачивается от любого нажатия вне него; исключение — область результатов поиска
                // (вся карточка контента на вкладке «Поиск»: результаты, подсказки, фильтры).
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if ((searchOpen || searchSheet) && ev.type == PointerEventType.Press) {
                            val pos = ev.changes.first().position
                            val inSearch = searchBounds.contains(pos)
                            val inResults = (tab == 2 && cardBounds.contains(pos)) || (searchSheet && sheetBounds.contains(pos))
                            // кнопка загрузок смещается, когда строка поиска сворачивается: не сворачиваем до самого нажатия,
                            // иначе кнопка «уезжает» из-под курсора и срабатывает только со второго раза
                            val inDownloads = dlButtonBounds.contains(pos)
                            if (!inSearch && !inResults && !inDownloads) {
                                searchOpen = false
                                focusManager.clearFocus()
                                if (searchSheet) searchSheet = false // нажатие вне окна поиска закрывает и его
                            }
                        }
                    }
                }
            }
        ) {
            Column(Modifier.fillMaxSize().padding(top = topInset)) {
            Row(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp))) {
            // Вкладки слева: рейка по центру по высоте, плеер остаётся на всю ширину внизу
            ScreenNavRail(s)
            // При переключении вкладки содержимое плавно проявляется и чуть «выезжает» снизу
            // Animatable создаётся заново прямо при смене вкладки (с нуля), иначе новое содержимое на кадр
            // мелькало полностью видимым, а потом «проигрывалось» второй раз
            val tabAnim = remember(tab) { Animatable(0f) }
            LaunchedEffect(tab) { tabAnim.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
            // Область контента — отдельная «карточка»: своё скругление, цвет и тонкая рамка; рейка, заголовок
            // окна и плеер остаются на цвете рамки интерфейса.
            val cardShape = RoundedCornerShape(18.dp)
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 8.dp)
                    .onGloballyPositioned { cardBounds = it.boundsInRoot() }
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), cardShape)
            ) {
            Column(
                Modifier.fillMaxSize().graphicsLayer {
                    // вкладка разворачивается: проявляется, поднимается снизу и чуть увеличивается
                    val v = tabAnim.value
                    alpha = v
                    translationY = (1f - v) * 16.dp.toPx()
                    scaleX = 0.97f + 0.03f * v
                    scaleY = 0.97f + 0.03f * v
                }
            ) {
                ScreenHeader(s)

                ScreenStatusMessage(
                    visible = !searchSheet,
                    importing = importing,
                    info = info,
                    error = error,
                    onDismissInfo = { info = null },
                    onDismissError = { error = null }
                )

                if (tab == 0) {
                    ScreenHomeTab(s)
                } else if (tab == 1) {
                    ScreenLibraryBody(s)
                } else if (tab == 2) {
                    // ========================= Вкладка «Поиск» =========================
                    ScreenSearchPane(s, Modifier.weight(1f))
                } else if (tab == 3) {
                    ScreenSettingsTab(s)
                } else {
                    ScreenHistoryTab(s)
                }

                if (tab == 2 && pendingSel > 0) {
                    SelectionBar(
                        count = pendingSel,
                        onDownload = startBatch,
                        onClear = { selected = emptySet() }
                    )
                }

            }
            }
            }
            UpdateBanner()
            ListenVocals(player, current?.file, isPlaying)
            if (current != null) PrefetchLyrics(player, current.title, current.artist, current.file)
            if (current != null) {
                MiniPlayer(
                    player, current, isPlaying,
                    shuffle = shuffle,
                    repeatMode = repeatMode,
                    onToggleShuffle = toggleShuffle,
                    onCycleRepeat = cycleRepeat,
                    volume = volume,
                    morph = morph,
                    onOpen = { expanded = true }
                )
            }
            }

            // Загрузки — выпадающая панель под кнопкой, как и поиск: страница под ней остаётся на месте
            ScreenDownloadsSheet(s)

            ScreenSearchSheet(s)

            ScreenFullPlayer(s)

            // Полоса заголовка окна лежит поверх всего; между названием и кнопками окна — поиск и загрузки
            ScreenTitleBar(s)
        }
    }
}
