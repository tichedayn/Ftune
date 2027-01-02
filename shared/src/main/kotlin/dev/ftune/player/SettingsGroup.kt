package dev.ftune.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 6.dp)
    )
    // Фон карточки совпадает с фоном строк: иначе строка (ListItem) рисует свой прямоугольник
    // с острыми углами поверх скруглённой рамки
    OutlinedCard(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = ListItemDefaults.containerColor)
    ) {
        // Высоту карточки меняет только содержимое (Expandable и др.) — второй animateContentSize здесь
    // отставал от него, и кнопки раскрытого раздела обгоняли рамку карточки.
    // подсветка строк при наведении обрезается по скруглённой рамке карточки
        Column(Modifier.clip(CardDefaults.outlinedShape).padding(vertical = 4.dp), content = content)
    }
}

/** Страница настроек: [category] — мелкий заголовок группы, [title] — название, [summary] — подсказка под названием, [icon] — значок. */
class SettingsPageInfo(val category: String, val title: String, val summary: String, val icon: ImageVector)

private fun pageFadeSpec(): androidx.compose.animation.ContentTransform =
    fadeIn(tween(200, delayMillis = 90)) togetherWith fadeOut(tween(90))

@Composable
private fun PageBadge(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PageHeader(info: SettingsPageInfo, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(info.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(info.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Настройки (одинаково на ПК и на Android), вертикально: категория → страница → содержимое.
 *  - широкое окно (ПК, планшет): слева панель страниц с мелкими заголовками категорий и значками,
 *    справа открытая страница с крупным названием;
 *  - узкое окно (телефон): список категорий, нажатие открывает страницу, «‹» или «Назад» возвращает к списку.
 * Страницы не двигаются в стороны: старая гаснет, новая проявляется на том же месте, поэтому ничего
 * не обгоняет и не заезжает под соседнюю страницу.
 */
@Composable
fun SettingsPager(
    pages: List<SettingsPageInfo>,
    modifier: Modifier = Modifier,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    page: @Composable (Int) -> Unit
) {
    var current by rememberSaveable { mutableStateOf(0) }
    var opened by rememberSaveable { mutableStateOf(false) }
    val navShape = RoundedCornerShape(14.dp)
    BoxWithConstraints(modifier) {
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(236.dp).fillMaxHeight().padding(start = 12.dp, top = 8.dp, bottom = 12.dp)) {
                    Column(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp))
                            .verticalScroll(rememberScrollState()).padding(8.dp)
                    ) {
                        pages.forEachIndexed { i, info ->
                            if (i == 0 || pages[i - 1].category != info.category) {
                                Text(
                                    info.category.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 12.dp, top = if (i == 0) 6.dp else 16.dp, bottom = 4.dp)
                                )
                            }
                            val on = i == current
                            val bg by animateColorAsState(
                                if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, tween(200), label = "navBg"
                            )
                            val fg by animateColorAsState(
                                if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                tween(200), label = "navFg"
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(navShape).background(bg)
                                    .clickable { current = i }.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(info.icon, null, Modifier.size(20.dp), tint = fg)
                                androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
                                Text(
                                    info.title, color = fg, maxLines = 1, fontSize = 14.sp,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                AnimatedContent(
                    targetState = current,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = { pageFadeSpec() },
                    label = "settingsPage"
                ) { index ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                            PageHeader(pages[index], Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 2.dp))
                            page(index)
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
                    }
                }
            }
        } else {
            backHandler(opened) { opened = false }
            AnimatedContent(
                targetState = opened,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { pageFadeSpec() },
                label = "settingsRoot"
            ) { isOpen ->
                if (!isOpen) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        pages.map { it.category }.distinct().forEach { category ->
                            SettingsGroup(category) {
                                pages.forEachIndexed { i, info ->
                                    if (info.category == category) {
                                        ListItem(
                                            headlineContent = { Text(info.title) },
                                            supportingContent = { Text(info.summary) },
                                            leadingContent = { PageBadge(info.icon) },
                                            trailingContent = { Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                            modifier = Modifier.clickable { current = i; opened = true }
                                        )
                                    }
                                }
                            }
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).clickable { opened = false },
                                contentAlignment = Alignment.Center
                            ) { Text("‹", fontSize = 28.sp, color = MaterialTheme.colorScheme.primary) }
                            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                            PageHeader(pages[current])
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                            page(current)
                            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Форма подсветки строки при наведении и нажатии: те же скругления, что и у самой подсветки. */
private val RowShape = RoundedCornerShape(14.dp)

/**
 * Строка настроек. Подменяет [androidx.compose.material3.ListItem] во всём пакете: строка слегка отступает
 * от краёв карточки и имеет скруглённые углы, поэтому подсветка при наведении и нажатии лежит ровно
 * внутри карточки, а не торчит острыми углами под её рамку.
 */
@Composable
fun ListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    androidx.compose.material3.ListItem(
        headlineContent = headlineContent,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp).clip(RowShape).then(modifier),
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/** Строка, которая по нажатию раскрывает содержимое. [forceOpen] — пока есть что показать. */
@Composable
fun Expandable(title: String, forceOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by androidx.compose.runtime.remember { mutableStateOf(false) }
    // появился прогресс или сообщение — раскрываемся, но свернуть всё равно можно
    androidx.compose.runtime.LaunchedEffect(forceOpen) { if (forceOpen) open = true }
    val shown = open
    val arrow by animateFloatAsState(if (shown) 180f else 0f, tween(260), label = "expandArrow")
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Text("▼", modifier = Modifier.rotate(arrow)) },
        modifier = Modifier.clickable { open = !open }
    )
    AnimatedVisibility(
        visible = shown,
        // размер и прозрачность идут одинаково долго и с одной кривой: кнопки не исчезают раньше, чем сворачивается карточка
        enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(300, easing = FastOutSlowInEasing)),
        exit = shrinkVertically(tween(300, easing = FastOutSlowInEasing)) + fadeOut(tween(300, easing = FastOutSlowInEasing))
    ) {
        Column(content = content)
    }
}
