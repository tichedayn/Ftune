# Ftune

[English](README.md) | **[Русский](README_RU.md)**

[![Telegram](https://img.shields.io/badge/Telegram-channel-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)
## Site https://tichedayn.github.io/Ftune
A music player with track search and download, playlists and collection import. Two versions that share one data format:

| Folder | What it is | Tech |
|---|---|---|
| [`desktop/`](desktop) | Windows / macOS / Linux | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Android 7.0+ (minSdk 24) | Kotlin, Jetpack Compose, Media3 |
| [`shared/`](shared) | Code used by both versions | Kotlin |

Your library, playlists, history and settings can be exported to ZIP/JSON and moved between the two versions in both directions.

## Download
Ready-made builds are on the [Releases](../../releases) page.

## Features
- Search, download and play music.
- Library, playlists and listening history.
- Import playlists by link (YouTube, Spotify, SoundCloud, Yandex Music and more) and from M3U, JSON, CSV or TXT files.
- Add your own tracks and edit their information.
- Move your whole library as a single ZIP.
- Equalizer (10 bands, presets) and track crossfade in Settings → Sound; the equalizer is also in the player’s “three dots” menu.
- Themes, Russian and English languages, update checks.

Version history: [GLOBALCHANGES.md](GLOBALCHANGES.md).



### Desktop (JDK 17–21)
```bash
cd desktop
./gradlew run                 # run (Windows: gradlew run)
./gradlew packageMsi          # .msi; also packageDmg / packageDeb
./gradlew createDistributable # app image for the Windows Setup .exe
```
An installer must be built on the OS it targets. `.msi` on Windows requires WiX Toolset 3.x. The dark Setup `.exe` is built from the app image with Inno Setup 6.6+: `iscc /DAppVersion=1.0.6 desktop/packaging/ftune.iss` (see `.github/workflows/desktop-release.yml`). Output: `desktop/build/compose/binaries/main/`.

### Android
Open the `android/` folder in a recent Android Studio (the project uses `compileSdk 37`) and run the `app` configuration.

## Disclaimer
The app can find and download audio from third-party services and parse their public pages. This may violate those services' terms of use and copyright law in your country. Download only what you have the right to, and use the app at your own risk. The project is not affiliated with any of these services and does not distribute protected content. For this reason the app is not suitable for publication on Google Play or the Microsoft Store.

## News and contact
Updates, releases and feedback: [t.me/napisalgovna](https://t.me/napisalgovna). Bugs and feature requests are welcome in [Issues](../../issues).

## License
[GNU GPL v3](LICENSE). The project uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0), so it is distributed under GPL-3.0 as well. Other main libraries: OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (optional fallback engine), JavaFX, Coil (Android), Media3 (Android).
