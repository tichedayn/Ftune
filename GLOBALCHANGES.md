# Список изменений Ftune

Номера 0.x условные: они восстановлены по датам сборок и различиям в коде. Даты приблизительные.

## [Не выпущено]

### Добавлено
- Таймер сна на 15, 30, 45, 60 и 90 минут (Android и ПК).
- Пункт «Копировать название» в меню трека.
- Тесты импорта из файлов и очереди воспроизведения.

### Изменено
- Темы в настройках убраны в одну кнопку с окном выбора.
- Общий код Android и ПК вынесен в папку `shared`.
- Версия берётся из настроек сборки.
- Крупные файлы частично разделены.

### Исправлено
- Зависание при выделении текста, в том числе в «О приложении». Обычный текст экранов больше не выделяется.

## [1.0.1] — 13 декабря

### Добавлено
- Раздел «О приложении»: версия, что нового, связь, отчёт об ошибке с кнопкой «Копировать», данные и конфиденциальность, лицензии.
- Темы: Лес, Неон, Рубин, Арктика, Мёд, Полночь (чёрная для AMOLED), Мята, Мандарин, Сумерки. Всего 18.

### Изменено
- Пакет и `applicationId` переименованы в `dev.ftune.player`. На Android это отдельное приложение: библиотеку нужно перенести через экспорт и импорт ZIP.
- Убраны следы старого названия TubeAudio. Копии треков теперь идут в «Музыка/Ftune».
- Добавлены README и сборка в GitHub Actions.

### Исправлено
- Пауза не срабатывала при частых нажатиях (ПК).
- Массовое удаление треков стало быстрее.

## [0.5] — 10–12 декабря

### Оформление
- Темы оформления со светлым и тёмным вариантом. Пробная тема «Стекло» заменена восемью цветными.
- Большой плеер вырастает из нижней полосы, значки плавно превращаются, фон пульсирует в такт басу (ПК).
- Новая плоская полоса свёрнутого плеера.
- Свои обложки плейлистов и составные обложки из нескольких треков.
- Играющий трек выделен рамкой.

### Управление
- Повторное нажатие на играющий трек ставит паузу.
- Кнопка «Играть» у плейлиста превращается в «Паузу».
- Запоминаются трек и позиция после перезапуска.
- Полный сброс данных с подтверждением.

### ПК
- Поиск в верхней полосе и компактный поиск по библиотеке.
- Запускается только одна копия приложения.
- Переделана рамка окна: есть родная системная и экспериментальный прозрачный верх.
- Горячие клавиши принимают любые сочетания и по умолчанию выключены.
- Выделение и копирование текста мышью.

### Android
- Появились история, сортировка, редактирование треков, добавление своих файлов и темы.

### Исправлено
- Треки не удалялись, пока файл был открыт плеером (ПК).
- Неверная длительность «10 секунд» у импортированных и скачанных треков.
- Белые и чёрные полосы при изменении размера окна.
- Окно улетало за верхний край при перетаскивании.

## [0.4] — 9 декабря

### Добавлено
- Импорт из Яндекс Музыки.
- История прослушивания: недавние и часто слушаемые.
- Сортировка библиотеки.
- Изменение названия, исполнителя и обложки трека (ПК).
- Добавление своих файлов с компьютера.
- Настраиваемые горячие клавиши.
- Аудиодвижки JavaFX и JavaSound, VLC как запасной.
- Своя рамка окна.

## [0.3] — 8 декабря

### Добавлено
- Главная вкладка и плейлисты.
- Очередь воспроизведения, «Играть следующим».
- Обновлённый плеер.
- Открытие расположения файла.
- ПК: громкость, сворачивание в трей, управление из трея.

## [0.2] — 7 декабря

### Добавлено
- Импорт плейлистов, включая Spotify и SoundCloud, с подбором аудио.
- Настройки, группы треков, тёмная тема.
- Очередь загрузок.
- Экспорт и импорт библиотеки в ZIP.
- Первая версия для ПК.

## [0.1] — 6 декабря

### Добавлено
- Первая версия для Android.
- Поиск и скачивание треков.
- Плеер с повтором и перемешиванием.
- Импорт коллекции по ссылке и из M3U, JSON, TXT.
- Копирование в папку «Музыка».


# Ftune Changelog

The 0.x version numbers are nominal: they were reconstructed from build dates and code differences. Dates are approximate.

## [Unreleased]

### Added
- Sleep timer for 15, 30, 45, 60 and 90 minutes (Android and desktop).
- “Copy title” item in the track menu.
- Tests for file import and the playback queue.

### Changed
- Themes in Settings are now behind a single button that opens a picker.
- Code common to Android and desktop moved to the `shared` folder.
- The version is taken from the build settings.
- Large files partially split up.

### Fixed
- Freeze when selecting text, including on the About screen. Ordinary on-screen text can no longer be selected.

## [1.0.1] — December 13

### Added
- About section: version, what’s new, contact, error report with a Copy button, data and privacy, licenses.
- Themes: Forest, Neon, Ruby, Arctic, Honey, Midnight (black, for AMOLED), Mint, Tangerine, Twilight. 18 in total.

### Changed
- Package and `applicationId` renamed to `dev.ftune.player`. On Android this is a separate app: move your library using ZIP export and import.
- Removed traces of the old TubeAudio name. Track copies now go to `Music/Ftune`.
- Added a README and GitHub Actions builds.

### Fixed
- Pause did not work when pressed rapidly (desktop).
- Bulk track deletion is faster.

## [0.5] — December 10–12

### Appearance
- Color themes with light and dark variants. The experimental “Glass” theme was replaced with eight color themes.
- The full player expands from the bottom bar, icons morph smoothly, the background pulses to the bass (desktop).
- New flat mini player bar.
- Custom playlist covers and collage covers made from several tracks.
- The playing track is highlighted with a border.

### Controls
- Clicking the playing track again pauses it.
- A playlist’s Play button turns into Pause.
- The track and position are remembered after a restart.
- Full data reset with confirmation.

### Desktop
- Search in the top bar and compact library search.
- Only one instance of the app can run.
- Reworked window frame: the native system frame plus an experimental transparent top.
- Hotkeys accept any key combination and are off by default.
- Text selection and copying with the mouse.

### Android
- Added history, sorting, track editing, adding your own files, and themes.

### Fixed
- Tracks could not be deleted while the player had the file open (desktop).
- Imported and downloaded tracks showing a wrong duration of 10 seconds.
- White and black stripes when resizing the window.
- The window flying off the top of the screen when dragged.

## [0.4] — December 9

### Added
- Import from Yandex Music.
- Listening history: recent and most played.
- Library sorting.
- Editing a track’s title, artist and cover (desktop).
- Adding your own files from the computer.
- Customizable hotkeys.
- JavaFX and JavaSound audio engines, with VLC as a fallback.
- Custom window frame.

## [0.3] — December 8

### Added
- Home tab and playlists.
- Playback queue and “Play next”.
- Updated player.
- Open file location.
- Desktop: volume control, minimize to tray, tray controls.

## [0.2] — December 7

### Added
- Playlist import, including Spotify and SoundCloud, with audio matching.
- Settings, track groups, dark theme.
- Download queue.
- Library export and import as ZIP.
- First desktop version.

## [0.1] — December 6

### Added
- First Android version.
- Track search and download.
- Player with repeat and shuffle.
- Collection import by link and from M3U, JSON and TXT.
- Copying to the Music folder.
