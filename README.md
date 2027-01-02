<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:7F5AF0,100:2CB67D&height=220&section=header&text=Ftune&fontSize=80&fontColor=ffffff&fontAlignY=38" width="100%" alt="">

<img src="desktop/src/main/resources/icon.png" alt="Ftune" width="96">

### Your music. Your library. Your way.

A music player for Windows, macOS, Linux and Android

[![Windows](https://img.shields.io/badge/Download_for-Windows-0078D4?style=for-the-badge&logo=windows11&logoColor=white)](https://github.com/tichedayn/Ftune/releases/latest)
[![Android](https://img.shields.io/badge/Download-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/tichedayn/Ftune/releases/latest/download/Ftune.apk)

[![Release](https://img.shields.io/github/v/release/tichedayn/Ftune?style=flat-square&color=7F5AF0)](https://github.com/tichedayn/Ftune/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/tichedayn/Ftune/total?style=flat-square&color=2CB67D)](../../releases)
[![Stars](https://img.shields.io/github/stars/tichedayn/Ftune?style=flat-square&color=f5b301)](../../stargazers)
[![Telegram](https://img.shields.io/badge/Telegram-channel-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/fftune)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue?style=flat-square)](LICENSE)

[🌐 Website](https://tichedayn.github.io/Ftune/) · **English** | [Русский](README_RU.md)

</div>

## 🎧 Features

| | | |
|:-:|---|---|
| 🔎 | **Search & download** | By title or link, in batches |
| 📚 | **Your library** | Local files, tags and covers |
| 📥 | **Playlist import** | YouTube, Spotify, SoundCloud, Yandex Music, M3U, JSON, CSV, TXT |
| 🎚️ | **Sound** | 10-band equalizer and crossfade |
| ✨ | **Clean screen** | Just the cover, title and timeline, with optional pulse |
| 🔁 | **Portable collection** | One ZIP between desktop and Android |
| 🎨 | **Personalisation** | Themes, light and dark, RU / EN |

## 🖼️ Screenshots

<div align="center">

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

</div>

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

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:7F5AF0,100:2CB67D&height=120&section=footer" width="100%" alt="">
