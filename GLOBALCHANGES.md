# Ftune changelog

[Русская версия](GLOBALCHANGES_RU.md)

## [1.0.18]
- Clear queue button
- Clean screen can be opened from the three-dot menu, tap to exit
- Clean screen settings: delay and pulse
- The blurred background cache no longer stores duplicates
- Sharper cover art in the desktop full player
- Custom title bar: smooth dragging, edge snapping, minimize and close animations
- Clean screen in the full player after 30 seconds of inactivity
- Fixed Ctrl hotkeys
- Pulse added on Android, moved to Sound and off by default

## [1.0.17]
- The queue scrolls when a track is dragged past the edge of the list
- Hotkeys no longer fire while typing
- Export and import sections reset after you leave them
- Erasing the search query clears the results
- ZIP backups now include lyrics, timing offsets, clip cuts and .lrc files
- Edit title, artist and cover while a track is playing
- Changing playlist covers is back
- Downloaded tracks are now detected by source link
- Fixed the library jumping when selecting tracks
- Export and import sections collapse again
- Reset and delete now clean up files properly
- The log keeps only the current day
- "Add to queue" moved to the menu, new icons

## [1.0.16]

- Load and save lyrics as .lrc files
- One-touch sync: hold a line while it is being sung
- Lyrics choice checks whether other services confirm the timing
- The vocal offset no longer changes mid-song and lines do not jump back
- Shared lyrics and interface code for Android and desktop

## [1.0.15]

- SoundCloud search and download next to YouTube
- Fixed seeking in tracks joined from segments (SoundCloud): m4a files are rewritten without re-encoding
- Lyrics are searched and cached as soon as a track starts
- The main lyrics services are queried at the same time
- Synced lyrics of a matching track come before plain ones; a manually chosen version is no longer overwritten
- Vocal alignment needs several matching phrases and survives seeking
- Tapping a line seeks slightly before its timestamp
- Pins, saved lyrics and the offset survive renaming
- Clearing the lyrics cache also clears it from memory
- A notice about a new version at startup
- Desktop: the tray mini player uses the window theme

## [1.0.14]

- Fixed lyrics timing on the first play of a track and vocal alignment when lyrics are opened later
- If no lyrics are found, search falls back to title only, then artist only
- Fixed aligning the start of lyrics to vocals in YouTube videos; off by default
- ZIP and JSON keep pins and date added
- Lyrics search no longer restarts after collapsing the player
- “prod. by” is removed from titles
- Version marks (instrumental, remix…) are shown small and dimmed
- “feat.” is shown small and dimmed
- Queue: track covers, drag to reorder instead of arrows
- The download counter is gray; red is for errors only
- Redesigned language dialog
- Downloads use the official track cover when one is found
- Better title and artist detection: official YouTube audio uses the video description
- Titles like “Artist- Title”, “Artist “Title””, “Title | Artist” are now parsed

## [1.0.13]

- Lyrics search: queries containing «ё» are retried with «е»
- Downloads: up to three retries on HTTP 403 before looking for a replacement
- Lyrics: Lyprio support (needs URL and key in LyprioConfig.kt)
- Fallback YouTube Music search no longer depends on NewPipeExtractor

## [1.0.12]

- Fixed the custom theme: no longer transparent, light and dark modes switch correctly
- New Telegram icon
- Android: the play button morph is back
- Downloads are listed top to bottom in the order added
- ZIP and JSON export keep track source links
- SoundCloud: the artist is no longer repeated in titles on playlist import
- Tapping the cover moves it smoothly up above the lyrics and back down
- Scrolling lyrics by hand shows a “Back to current line” button; it hides after 4 seconds without touch
- Softer lyric line highlight that follows the width of the text
- Lyrics: offset and source picker moved to the three-dot menu, added a 1-second step
- Larger lyrics with more room, the current line stands out, smoother word highlighting
- “About track” sits above “Show file location” in the player menu; icon on the Telegram link
- New lyrics sources: Musixmatch, Better Lyrics, Kugou
- Lyrics timing auto-adjusts to vocal entries
- Lyrics compared across services, version picker, word highlighting and cache
- No highlight when tapping the cover; the library opens at the top
- Queue: “Add to queue” on right-click and selection
- Clicking a search result plays the whole list
- Lyrics button in the player
- Vocal pulse reacts faster
- Grouped themes and a three-color custom theme with a color wheel
- Lyrics search finds more tracks: several query variants (clean title, first artist, swapped order), exact LRCLIB lookup, a second pass with a wider duration tolerance, and line-synced lyrics are preferred
- New tracks get clean names automatically (“Artist - Title (Official Video)” becomes title + artist); can be turned off in Settings
- Icons in dialog titles and in the About section

## [1.0.11] — December 21

- New: the PC pulse can also react to vocals; ZIP export keeps covers in a separate folder and no longer adds text files (old archives still import); missing English strings added.
- New: volume normalization (PC and Android), pulse sensitivity and a separate "Pulse" window in Settings → Behavior on PC, a wider equalizer window with draggable presets.
- Fix: search error and hint lines (PC and Android) now have a close button and disappear on their own after a few seconds instead of hanging on screen.

## [1.0.10] — December 21


- Fix: if a search has already started, closing search (the sheet, the tab, or leaving the tab) cancels it: a late reply no longer shows up, the progress indicator stops and no error pops up.
- Visual: the tray mini-player on PC now appears as smoothly as it closes (the opening animation used to be invisible).
- Visual: the beat pulse on PC is livelier: brighter flash and wider background glow (now in the cover colour), the cover bounces on the beat (strength and bounce are adjustable in Settings → Behavior), and the detector catches more hits and holds the flash a bit longer.
- Visual: on Android opening a playlist no longer leaves a "square" drifting down from the bottom bar: only the buttons slide away, the background changes colour in place.

## [1.0.9] — December 20

- Fix: the Windows installer no longer asks for a restart ("previous installation was not completed"); it clears Ftune's pending Windows file operations itself.
- Fix: in-app update on PC failed when Ftune was installed in a path with a space (Program Files).
- Fix: YouTube track downloads should no longer fail with HTTP 403.
- Fix: on Android the library search field no longer moves off screen while typing.
- Fix: YouTube Music search reads the response a second way when the main parser finds no tracks.
- Added: search history, single-gesture track selection, pinned tracks and a right-click track menu.
- Added: 16 new themes (also on Android).
- Visuals: Settings are a vertical list of categories and pages, the same on PC and Android (a side list on wide windows, a category list with a back button on phones); pages fade in place instead of sliding.
- Visuals: reworked highlights and interface styling.
- Fix: search and downloads through a VPN or restrictive network, YouTube Music search, errors when downloading a picked track.
- Fix: the error log now lists the newest entries first.
- Fix: on Android the mini player now slides down together with the bottom bar when a playlist opens, instead of hanging and dropping.
- Fix: Import and Export sections in Settings expand and collapse in step with their card.
- Added: "Pin" in the three-dot menu of a library track on Android.
- Fix: on Android the library search field and sort button stay pinned at the top while the list scrolls.
- Fix: music search no longer retries an honestly empty YouTube Music answer; it tries the query YouTube suggests and YouTube Music clips before falling back to plain YouTube, and says so when it changed the query.
- Visuals: Settings pages got icons and a large title; on PC the Import/Export buttons are tonal with a round icon.
- Technical: NewPipeExtractor and other libraries updated.
- Fixed: the About dialog crashing on Android (adaptive icon).
- Added: import of JSON, CSV and M3U link lists in Settings → Data, next to the ZIP import; the separate "Import and export" tab is removed, its notes moved into the Data page.

## [1.0.8] — December 19

- Optimization: opening and closing a playlist is smoother, and the bottom bar no longer re-measures the screen during the animation.
- Optimization: the PC update now downloads only the ready app and installs it without launching the installer.
- Fix: the theme and “Dynamic themes” were not carried over by library export and import; they now transfer between PC and Android.
- Fix: the PC installer never asks to restart the computer.
- Fix: “Music” and “Videos” search returned the same results; music is now picked by length and channel type, and the app tells you if YouTube Music does not respond.
- Visuals: the Android bottom bar now slides down smoothly when a playlist opens instead of vanishing.
- Visuals: on PC the “Add tracks” button now appears and hides smoothly.
- Technical: on the very first launch the PC volume is 25%.
- Technical: the in-app update on Windows replaces the files itself and starts Ftune again.
- Technical: added tests for theme transfer, the starting volume and update archive checks.
## [1.0.7] — December 18

- Added a button to stop all downloads at once.
- Fixed the installer being missing during in-app updates on PC.
- Fixed SoundCloud and Spotify import; both import buttons now accept the same links.
- Library ZIP export and import now work in both directions between old and new versions and between PC and Android.
- Fixed ZIP import silently adding nothing from some older archives; it now reports what went wrong.
- Fixed the lowest volume setting muting playback completely.
- Made library search more compact.

## [1.0.6] — December 17

- Android: the equalizer now works (it had no effect before) and reconnects correctly when the audio session changes.
- Equalizer and crossfade are back in Settings → “Sound”; fixed their switches and sliders not reacting.
- New dark Windows installer: replaces a copy from the old .msi and is used for in-app updates.
- Playlist covers on Home and in the library are picked once per launch.
- Android: search clears when you leave the tab; “Copy title” now has an icon and sits where it does on PC.
- Fixed YouTube Music search
- Two new themes
- Fixed low volume of .webm tracks.

## [1.0.5] — December 17

- Equalizer (10 bands, presets) and crossfade (1–12 seconds) in Settings → “Sound”; both are included in library export and import.
- PC: tray mini player and adding tracks by dragging in files or folders.
- Android: swipe a track right to left to play it next.

## [1.0.4] — December 16

- Fixed bugs, including installing updates on Android and desktop, and improved overall stability.
- Updated track downloading: it is faster and more reliable.
- Updated the interface: smoother and more polished.
- Refined the sound pulse: the background reacts to the music more accurately.
- Other minor improvements.

## [1.0.3] — December 16

- Added app updates without having to look for new versions manually.
- The interface is now available in two languages: Russian and English.
- Expanded appearance and personalization options.
- Search and downloads are more convenient and less disruptive to the rest of the app.
- Simplified track and playlist management, and volume control on Android.
- Smoother, more stable interface; fixed volume and Android build issues.
- Fixed minor search and visual issues.
- Android: the downloads button is now compact, the same size in every state, and highlights across its whole shape.
- Android: the “Nothing found” message now appears only inside search.

## [1.0.2] — December 14

- Added a sleep timer and a “Copy title” action.
- Simplified theme selection in Settings.
- Fixed freezes when selecting text.
- Internal improvements to shared code and tests.

## [1.0.1] — December 13

- Added app information and help with bug reporting.
- Expanded appearance options and playback controls.
- Changed the app identifier: on Android the new version installs separately, so move your library via export and import.
- More stable playback and interface, faster library operations.
- Set up automated project builds.

## [1.0.0] — December 12

- Android and desktop versions brought to the same feature set with a shared library format.
- Added library search and sorting, listening history, track editing and adding your own files on Android.
- Library export and import now include settings, playlists and history.
- Added customizable hotkeys and a custom window frame on desktop.
- Improved playlist covers.
- Fixed track deletion and wrong durations of downloaded tracks.

## [0.5] — December 10–12

- Expanded appearance options for the app and playlists.
- Playback is easier to follow and is remembered between launches.
- The Android version gained more library features.
- Improved search, controls and window behavior on desktop.
- Fixed track deletion and duration issues.

## [0.4] — December 9

- Expanded music import and library features.
- Added listening history and track information editing.
- Improved playback, controls and appearance on desktop.

## [0.3] — December 8

- Introduced playlists and a playback queue.
- Expanded file and player controls on desktop.

## [0.2] — December 7

- Released the first desktop version.
- Added playlist import and library transfer.
- Expanded track downloading, settings and appearance.

## [0.1] — December 6

- First Android version: music search, download and playback, collection import.
