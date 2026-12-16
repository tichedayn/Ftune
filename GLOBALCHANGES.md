# Ftune changelog

[Русская версия](GLOBALCHANGES_RU.md)

Versions 0.x are approximate: they were reconstructed from build dates and code differences. Dates are approximate.

## [1.0.3] — December 16

### Added
- Update check and install in Settings → About. Android downloads the APK of the latest release and opens the installer (it must be signed with the same key). Desktop: on Windows the `.msi` is downloaded and launched, on other systems the release page opens.
- App language selection (Russian, English or system default) and full English localization.
- Themes: 30 instead of 18. New: Aurora, Lava, Candy, Sand, Steel, Orchid, Lime, Sky, Wine, Cyberpunk, Galaxy, Sage.
- "Dynamic themes" switch: palettes smoothly change into one another about every 45 seconds.
- Search opens as a window over any screen without switching tabs (Android: bottom sheet, desktop: side panel). "Open as tab" opens the regular Search tab.
- Desktop: downloads in a slide-over panel instead of a separate "Downloading…" strip. Android: downloads open in a window from the icon.
- Desktop: "Background pulse to the music" setting; right-click track menu with "Copy title" and "Select".
- Playlist menu opens with right-click (desktop) and long-press on the title (Android).
### Changed
- Dialogs, menus and text selection color follow the selected theme.
- Switches in Settings are smaller. Desktop: tracks are selected by long-press only.
- Playlist "⋮" buttons are smaller; removed on desktop.
- Android: volume boost removed.
### Fixed
- Android: lag when switching tabs and scrolling the library. The track list is loaded in the background and updated only when something changes; scroll position is kept.
- Android: stutter when swiping the player and a piece of blurred background showing when it expands.
- Android: the release APK came out "broken" (about 5 MB) because of R8 shrinking. Shrinking is off; the build now checks the signature and size.
- Desktop: volume on track change and first start was lower than set (JavaFX and VLC).

## [1.0.1] — December 13

### Added
- "About" section: version, what's new, contact, bug report details with a "Copy" button, data and privacy, licenses.
- Themes: Forest, Neon, Ruby, Arctic, Honey, Midnight (black for AMOLED), Mint, Tangerine, Twilight. 18 in total.
- Sleep timer for 15, 30, 45, 60 and 90 minutes (Android and desktop).
- "Copy title" item in the track menu.
- Tests for file import and the playback queue.
### Changed
- Package and `applicationId` renamed to `dev.ftune.player`. On Android this is a separate app: move your library via ZIP export and import.
- Track copies now go to "Music/Ftune".
- Themes in Settings are collected into one button with a picker window.
- Added a GitHub Actions build.
### Fixed
- Pause did not work on rapid presses (desktop).
- Bulk track deletion is faster.
- Freeze when selecting text, including in "About". Regular screen text is no longer selectable.

## [0.5] — December 10–12

### Added
- Themes with light and dark variants: eight colored ones replace the trial "Glass" theme.
- Custom playlist covers and composite covers from several tracks.
- The playing track is highlighted with a frame.
- Tapping the playing track again pauses it; a playlist's "Play" button turns into "Pause".
- Track and position are remembered after restart.
- Full data reset with confirmation.
- Desktop: search in the top bar and compact library search.
- Desktop: only one instance of the app runs.
- Desktop: native system window frame and an experimental transparent top.
- Desktop: hotkeys accept any combination and are off by default.
- Desktop: text selection and copying with the mouse; background pulse to the bass.
- Android: history, sorting, track editing, adding your own files, themes.
### Fixed
- Tracks were not deleted while the file was open in the player (desktop).
- Wrong "10 seconds" duration for imported and downloaded tracks.
- White and black bars when resizing the window.
- The window flew off the top edge when dragged.

## [0.4] — December 9

### Added
- Import from Yandex Music.
- Listening history: recent and most played.
- Library sorting.
- Editing a track's title, artist and cover (desktop).
- Adding your own files from the computer.
- Configurable hotkeys.
- JavaFX and JavaSound audio engines, VLC as a fallback.
- Custom window frame.

## [0.3] — December 8

### Added
- Home tab and playlists.
- Playback queue, "Play next".
- Open file location.
- Desktop: volume, minimize to tray, tray controls.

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
- Collection import by link and from M3U, JSON, TXT.
- Copying to the "Music" folder.
