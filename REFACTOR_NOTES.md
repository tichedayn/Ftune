# Рефакторинг UI

## Компоненты, вынесенные из больших Screen.kt

### Android
- `PlaylistSelectionDialog.kt` — диалоги плейлистов и удаления.
- `ImportCollectionDialog.kt` — UI импорта коллекции.
- `LibrarySelectionToolbar.kt` — панель действий при выборе треков, сообщения/ошибки и пустое состояние библиотеки.

### Desktop
- `ImportCollectionDialog.kt` — UI импорта коллекции.
- `LibrarySelectionToolbar.kt` — панель действий при выборе треков, сообщения/ошибки и пустое состояние библиотеки.
- `NavigationRailTab.kt` — пункт правой панели навигации (если присутствует в исходном модуле).

### Shared
- `LangEnglish.kt` — английская таблица переводов.

## Принцип разделения
Состояние экрана и бизнес-операции остаются в `Screen.kt`; вынесенные composable-компоненты получают данные и обработчики через параметры. Это уменьшает связность и позволяет менять интерфейсные части независимо.

## Проверка
Компиляцию Android и Desktop необходимо выполнить Gradle-сборкой в окружении с доступными зависимостями. Успешная сборка в этой среде не подтверждена.


## Визуальные компоненты плеера

- Android `PlayerVisualAnimations.kt`: вынесены `PlayingRing` и `EqualizerOverlay`.
- Desktop `PlayerVisualAnimations.kt`: вынесены `PlayingRing` и `EqualizerOverlay`.

Обе функции оставлены с прежними сигнатурами и телами; места вызова не менялись.

### Размытие и фон обложек
- Android `PlayerArtworkVisuals.kt`: вынесены кэш размытия, уменьшение/размытие bitmap, предварительная подготовка следующей обложки и `BlurredCoverBackground`.
- Desktop `PlayerArtworkVisuals.kt`: вынесены дисковый кэш превью, подготовка уменьшенной копии, Skia-размытие, предварительная подготовка следующей обложки и `BlurredCoverBackground`.
- `PreloadNextBlur` сделана `internal`, поскольку вызывается из `PlayerUi.kt`; публичные точки входа и параметры сохранены.

### Таблица английских переводов
- Большая таблица `EN` разделена на небольшие файлы `LangEnglishPart1.kt` … `LangEnglishPart6.kt`.
- Итоговая карта собирается в исходном порядке через `+`, поэтому при совпадающих ключах сохраняется приоритет последнего значения, как у исходного `mapOf`.

### Общая логика библиотеки
- `shared/LibraryView.kt`: вынесена общая фильтрация треков по выбранному плейлисту в `tracksInGroup`. Android и Desktop `Screen.kt` используют одну реализацию вместо двух копий.
- Добавлена функция `visibleLibraryTracks` для получения полного отфильтрованного и отсортированного списка; текущий порядок обработки сохранён.


## Screen decomposition — library state (Android/Desktop)
- Both `Screen.kt` implementations now delegate the complete filtered/sorted library list to the shared `visibleLibraryTracks` function in `LibraryView.kt`, instead of repeating filter/sort composition locally.
- Android's background refresh snapshot was moved out of the `Screen` composable into `LibrarySnapshot.kt`; the IO refresh still builds one immutable snapshot and publishes the same fields in the same order.
- UI state ownership, callbacks, navigation, and playback remain in `Screen` to avoid changing lifecycle or transition behavior.


## Screen extraction — stage 3

- Added shared `SearchKindSelector.kt`; Android and Desktop now use the same search-type chip component while query execution remains in each platform `Screen`.
- Added Android `ScreenBottomNavigation.kt`; extracted the animated bottom navigation bar and its visual transitions. Tab/search-sheet state remains owned by `Screen`, passed through explicit parameters and callbacks.
- No navigation state or search behavior was moved into the extracted UI components.


## Полное разделение Screen.kt (ПК и Android)

`Screen.kt` (~2000 строк на каждой платформе) разрезан на файлы. Публичная сигнатура `Screen(...)` не менялась, вызывающий код (Main.kt / MainActivity) трогать не нужно.

**Идея.** Раньше всё состояние и вся логика были локальными переменными одной функции. Теперь они живут в классе `ScreenState`, а части интерфейса принимают его параметром (`fun X(s: ScreenState) { with(s) { ... } }`), поэтому код внутри перенесён без изменений.

### Состояние и логика (цепочка классов, один файл на тему)
- `ScreenStateCore.kt` — параметры Screen и базовое состояние
- `ScreenStateLibrary.kt` — библиотека, импорт и экспорт
- `ScreenStatePlayback.kt` — воспроизведение, производные списки, удаление, сброс
- `ScreenStateDownloads.kt` — очередь загрузок
- `ScreenStateSearch.kt` — поиск и импорт плейлистов
- `ScreenState.kt` — итоговый класс
- Android: `ScreenSaved.kt` — состояние `rememberSaveable` (вкладка, плейлист, запрос и т. д.), создаётся в `Screen()`

### Интерфейс
- `Screen.kt` — только сигнатура, создание `ScreenState` и вызов частей
- `ScreenEffects.kt` — все LaunchedEffect/SideEffect/DisposableEffect (и лаунчеры результатов на Android) в прежнем порядке
- `ScreenRoot.kt` — корневая разметка; `ScreenHeader`, `ScreenLibraryBody`, `ScreenHomeTab`, `ScreenSettingsTab`, `ScreenHistoryTab`, `ScreenSearchPane`, `ScreenFullPlayer`, `ScreenDialogs`
- ПК дополнительно: `ScreenNavRail`, `ScreenDownloadsSheet`, `ScreenSearchSheet`, `ScreenTitleBar`; Android: `ScreenDownloadsOverlay`

### Что важно знать
- Значения, которые раньше считались по ходу композиции (`current`, `pendingSel`, `totalBytes`, `shownTracks` и т. п.), стали `derivedStateOf`; в частях интерфейса они читаются в локальные `val` в начале, чтобы работали smart cast и прежняя семантика.
- Параметры `Screen` (тема, колбэки, `topInset`, `titleBar`, `resumeTick`) хранятся как состояние Compose и обновляются при каждой рекомпозиции.
- Проверка: сборку Gradle в этой среде выполнить не удалось (нет доступа к Maven). Исходные и новые файлы сравнивались компилятором Kotlin с заглушкой Compose runtime; новых ошибок, связанных с пропавшими переменными, нет. Обязательно прогоните `./gradlew :desktop:build` и `:android:app:assembleDebug` и пройдитесь по вкладкам, диалогам, поиску, загрузкам и смене языка/темы.


## Журнал ошибок без номеров строк

- В `AppLog` добавлена `inline fun <T> logged(context: String, block: () -> T): T?` — выполняет блок и пишет исключение в журнал вместо проброса.
- 88 мест `catch (loggedError: ...) { AppLog.error("Caught exception in Файл.kt:123", ...) }` получили стабильный контекст `Файл.функция` (при нескольких в одной функции — `#2`, `#3`).
- 45 однострочных `try { ... } catch (Throwable)` заменены на `AppLog.logged("Файл.функция") { ... }`. Остальные (многострочные, с `return`/`break`/`continue`, `try` как выражение, `catch (Exception)`) оставлены как были, изменён только текст контекста.
