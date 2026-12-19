package dev.ftune.player

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/**
 * Переход «карточка на главной → экран плейлиста / библиотеки» в одной вкладке.
 * Обложка летит от карточки к большой обложке на экране плейлиста (общий элемент), сам экран плавно
 * проявляется. Вне перехода (например, во вкладке «Библиотека») [LocalSharedNav] пуст, и модификатор ничего не делает.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
class SharedNav(
    val scope: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    /** Ключ плейлиста: имя или [ALL] для «Вся библиотека». Одинаков у карточки и у экрана. */
    val key: String
) {
    companion object { const val ALL = "__all__" }
}

val LocalSharedNav = compositionLocalOf<SharedNav?> { null }

/** Делает обложку общим элементом перехода; [key] — ключ плейлиста. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCover(key: String): Modifier {
    val nav = LocalSharedNav.current ?: return this
    val base = this
    return with(nav.scope) {
        base.sharedElement(rememberSharedContentState("cover:$key"), nav.visibility)
    }
}
