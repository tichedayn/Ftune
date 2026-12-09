# Ftune

[English](README.md) | **[Русский](README_RU.md)**

[![Telegram](https://img.shields.io/badge/Telegram-channel-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)

A music player with track search and download, playlists and collection import. Two versions that share one data format:

| Folder | What it is | Tech |
|---|---|---|
| [`desktop/`](desktop) | Windows / macOS / Linux | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Android 7.0+ (minSdk 24) | Kotlin, Jetpack Compose, Media3 |

Your library, playlists, history and settings can be exported to ZIP/JSON and moved between the two versions in both directions.

## Features
- Track search and download, download queue.
- Library with search and sorting, playlists (cover made from 1–4 tracks), listening history.
- Import playlists by link (YouTube, Spotify, SoundCloud, Yandex Music and more), or from M3U, JSON, CSV.
- Your own local tracks: artist and cover are read from tags; title, artist and cover can be edited.
- Export and import the whole library as a single ZIP.
- Desktop only: system tray, configurable hotkeys (in-window and global, off by default), custom window title bar, dark theme.

More details (in Russian): [desktop version](docs/DESKTOP_RU.md), [import guide](docs/IMPORT_GUIDE_RU.md), changelogs: [desktop](docs/CHANGES_desktop_RU.md), [Android](docs/CHANGES_android_RU.md).

## Build

### Desktop (JDK 17–21)
```bash
cd desktop
./gradlew run                 # run (Windows: gradlew run)
./gradlew packageExe          # installer; also packageMsi / packageDmg / packageDeb
```
An installer must be built on the OS it targets. `.exe` / `.msi` on Windows require WiX Toolset 3.x. Output: `desktop/build/compose/binaries/main/`.

A GitHub release is built automatically when you push a tag:
```bash
git tag v1.0.0 && git push origin v1.0.0
```

### Android
Open the `android/` folder in a recent Android Studio (the project uses `compileSdk 37`) and run the `app` configuration.

## Disclaimer
The app can find and download audio from third-party services and parse their public pages. This may violate those services' terms of use and copyright law in your country. Download only what you have the right to, and use the app at your own risk. The project is not affiliated with any of these services and does not distribute protected content. For this reason the app is not suitable for publication on Google Play or the Microsoft Store.

## News and contact
Updates, releases and feedback: [t.me/napisalgovna](https://t.me/napisalgovna). Bugs and feature requests are welcome in [Issues](../../issues).

## License
[GNU GPL v3](LICENSE). The project uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0), so it is distributed under GPL-3.0 as well. Other main libraries: OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (optional fallback engine), JavaFX, Coil (Android), Media3 (Android).
