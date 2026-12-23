<div align="center">

# Ftune

**Your music. Your library. Your way.**

A music player for desktop and Android — search, download, organise and take your collection with you.

[Website](https://tichedayn.github.io/Ftune/) · [Latest release](../../releases/latest) · [Telegram](https://t.me/napisalgovna)

[![Telegram](https://img.shields.io/badge/Telegram-channel-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[English](README.md) | [**Русский**](README_RU.md)

</div>

---

## About

Ftune is a music player for **Windows, macOS, Linux and Android**. It brings music search and playback together with a personal library, playlists and collection import.

The desktop and Android apps use the same data format, so you can move your library between them. Export your collection as a single ZIP archive and keep your music organised across devices.

## Screenshots

### Player

<table>
  <tr>
    <td width="50%">
      <img src="docs/img/rme1.webp" alt="Ftune player with album artwork" width="100%">
      <p align="center"><sub>Player with album artwork</sub></p>
    </td>
    <td width="50%">
      <img src="docs/img/rme2.webp" alt="Ftune player with lyrics view" width="100%">
      <p align="center"><sub>Lyrics view</sub></p>
    </td>
  </tr>
</table>

### Library and search

<table>
  <tr>
    <td width="50%">
      <img src="docs/img/rme3.webp"  alt="Ftune home screen and playlists" width="100%">
      <p align="center"><sub>Home screen and playlists</sub></p>
    </td>
    <td width="50%">
      <img src="docs/img/rme4.webp" alt="Ftune music search results" width="100%">
      <p align="center"><sub>Music search</sub></p>
    </td>
  </tr>
</table>

## Features

- **Search, download and play music** — find tracks by title or link, and download selected tracks in batches.
- **Personal music library** — keep your tracks together, add local files and edit track information.
- **Playlists and history** — create playlists, use cover art and revisit recently played music.
- **Playlist import** — import from YouTube, Spotify, SoundCloud, Yandex Music and other supported sources.
- **File import** — load playlists from M3U, JSON, CSV and TXT files.
- **Portable collection** — export your library, playlists, history and settings to ZIP/JSON and transfer them between desktop and Android.
- **Sound settings** — 10-band equalizer with presets and track crossfade. Find them in **Settings → Sound**; the equalizer is also available from the player's three-dot menu.
- **Personalisation** — multiple themes, light and dark modes, Russian and English interface.
- **Desktop convenience** — update checks and global media hotkeys.

## Downloads

Get ready-to-use builds from **[GitHub Releases](../../releases/latest)**.

| Platform | Requirements / technology |
|---|---|
| Windows | Desktop app |
| macOS | Desktop app |
| Linux | Desktop app |
| Android | Android 7.0+ (minSdk 24) |

## Project structure

| Folder | Description | Technology |
|---|---|---|
| [`desktop/`](desktop) | Windows / macOS / Linux app | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Android app | Kotlin, Jetpack Compose, Media3 |
| [`shared/`](shared) | Shared code and data format | Kotlin |

## Building from source

### Desktop

Requires **JDK 17–21**.

```bash
cd desktop
./gradlew run                 # Run (Windows: gradlew run)
./gradlew packageMsi          # Build an MSI installer
./gradlew packageDmg          # Build a DMG installer
./gradlew packageDeb          # Build a DEB package
./gradlew createDistributable # Build an app image
```

An installer must be built on the operating system it targets. Building an `.msi` on Windows requires WiX Toolset 3.x.

The Windows Setup `.exe` is built from the app image with Inno Setup 6.6+:

```bash
iscc /DAppVersion=1.0.6 desktop/packaging/ftune.iss
```

See [`.github/workflows/desktop-release.yml`](.github/workflows/desktop-release.yml) for the release workflow. Build output is placed in `desktop/build/compose/binaries/main/`.

### Android

Open the `android/` folder in a recent version of Android Studio and run the `app` configuration. The project uses **compileSdk 37**.

## Version history

See [`GLOBALCHANGES.md`](GLOBALCHANGES.md) for the version history and changes.

## Disclaimer

Ftune can search for and download audio from third-party services and process their publicly available pages. This may be restricted by those services' terms of use and by copyright law in your country.

Only download content you have the right to use. You are responsible for how you use the application. Ftune is not affiliated with the services listed above and does not host or distribute copyrighted music.

Because of the way third-party content access works, Ftune is not intended for publication on Google Play or the Microsoft Store.

## News, feedback and issues

- **Updates and community:** [Telegram channel](https://t.me/napisalgovna)
- **Bug reports and feature requests:** [GitHub Issues](../../issues)
- **Website:** [tichedayn.github.io/Ftune](https://tichedayn.github.io/Ftune/)

## License

Ftune is distributed under the **[GNU General Public License v3.0](LICENSE)**.

The project uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), which is licensed under GPL-3.0. Other main libraries include OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (optional fallback engine), JavaFX, Coil (Android) and Media3 (Android).
