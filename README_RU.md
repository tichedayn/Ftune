<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:7F5AF0,100:2CB67D&height=220&section=header&text=Ftune&fontSize=80&fontColor=ffffff&fontAlignY=38" width="100%" alt="">

<img src="desktop/src/main/resources/icon.png" alt="Ftune" width="96">

### Твоя музыка. Твоя библиотека. Твои правила.

Музыкальный плеер для Windows, macOS, Linux и Android

[![Windows](https://img.shields.io/badge/Скачать_для-Windows-0078D4?style=for-the-badge&logo=windows11&logoColor=white)](https://github.com/tichedayn/Ftune/releases/latest)
[![Android](https://img.shields.io/badge/Скачать-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/tichedayn/Ftune/releases/latest/download/Ftune.apk)

[![Release](https://img.shields.io/github/v/release/tichedayn/Ftune?style=flat-square&color=7F5AF0)](https://github.com/tichedayn/Ftune/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/tichedayn/Ftune/total?style=flat-square&color=2CB67D)](../../releases)
[![Stars](https://img.shields.io/github/stars/tichedayn/Ftune?style=flat-square&color=f5b301)](../../stargazers)
[![Telegram](https://img.shields.io/badge/Telegram-channel-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/fftune)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue?style=flat-square)](LICENSE)

[🌐 Сайт](https://tichedayn.github.io/Ftune/) · [English](README.md) | **Русский**

</div>

## 🎧 Возможности

| | | |
|:-:|---|---|
| 🔎 | **Поиск и загрузка** | По названию или ссылке, пачками |
| 📚 | **Своя библиотека** | Свои файлы, названия и обложки |
| 📥 | **Импорт плейлистов** | YouTube, Spotify, SoundCloud, Яндекс Музыка, M3U, JSON, CSV, TXT |
| 🎚️ | **Звук** | Эквалайзер на 10 полос и кроссфейд |
| ✨ | **Чистый экран** | Только обложка, название и таймлайн, по желанию с пульсом |
| 🔁 | **Перенос коллекции** | Один ZIP между ПК и Android |
| 🎨 | **Оформление** | Темы, светлая и тёмная, RU / EN |

## 🖼️ Скриншоты

<div align="center">

<table>
  <tr>
    <td width="50%">
      <img src="docs/img/rme1.webp" alt="Плеер Ftune с обложкой альбома" width="100%">
      <p align="center"><sub>Плеер с обложкой альбома</sub></p>
    </td>
    <td width="50%">
      <img src="docs/img/rme2.webp" alt="Плеер Ftune с отображением текста песни" width="100%">
      <p align="center"><sub>Режим текста песни</sub></p>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td width="50%">
      <img src="docs/img/rme3.webp" alt="Главный экран Ftune и плейлисты" width="100%">
      <p align="center"><sub>Главный экран и плейлисты</sub></p>
    </td>
    <td width="50%">
      <img src="docs/img/rme4.webp" alt="Результаты поиска музыки в Ftune" width="100%">
      <p align="center"><sub>Поиск музыки</sub></p>
    </td>
  </tr>
</table>

</div>

## Скачать

Готовые сборки доступны на странице **[GitHub Releases](../../releases/latest)**.

| Платформа | Требования / технология |
|---|---|
| Windows | Настольная версия |
| macOS | Настольная версия |
| Linux | Настольная версия |
| Android | Android 7.0+ (minSdk 24) |

## Структура проекта

| Папка | Описание | Технологии |
|---|---|---|
| [`desktop/`](desktop) | Версия для Windows / macOS / Linux | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Версия для Android | Kotlin, Jetpack Compose, Media3 |
| [`shared/`](shared) | Общий код и формат данных | Kotlin |

## Сборка из исходников

### Desktop

Требуется **JDK 17–21**.

```bash
cd desktop
./gradlew run                 # Запуск (Windows: gradlew run)
./gradlew packageMsi          # Сборка MSI-установщика
./gradlew packageDmg          # Сборка DMG-установщика
./gradlew packageDeb          # Сборка DEB-пакета
./gradlew createDistributable # Сборка app image
```

Установщик необходимо собирать в целевой операционной системе. Для сборки `.msi` в Windows требуется WiX Toolset 3.x.

Windows Setup `.exe` собирается из app image с помощью Inno Setup 6.6+:

```bash
iscc /DAppVersion=1.0.6 desktop/packaging/ftune.iss
```

Подробности — в [`.github/workflows/desktop-release.yml`](.github/workflows/desktop-release.yml). Результат сборки находится в `desktop/build/compose/binaries/main/`.

### Android

Открой папку `android/` в актуальной версии Android Studio и запусти конфигурацию `app`. Проект использует **compileSdk 37**.

## История изменений

История версий и список изменений находятся в [`GLOBALCHANGES.md`](GLOBALCHANGES.md).

## Важная информация

Ftune может искать и скачивать аудио из сторонних сервисов, а также обрабатывать их общедоступные страницы. Это может противоречить условиям использования этих сервисов и законодательству об авторском праве в твоей стране.

Скачивай только тот контент, на использование которого у тебя есть право. Ответственность за использование приложения лежит на пользователе. Ftune не связан с перечисленными сервисами, не размещает и не распространяет защищённую авторским правом музыку.

Из-за особенностей работы со сторонними источниками Ftune не предназначен для публикации в Google Play и Microsoft Store.

## Новости, обратная связь и ошибки

- **Обновления и сообщество:** [Telegram-канал](https://t.me/napisalgovna)
- **Сообщить об ошибке или предложить функцию:** [GitHub Issues](../../issues)
- **Сайт:** [tichedayn.github.io/Ftune](https://tichedayn.github.io/Ftune/)

## Лицензия

Ftune распространяется под лицензией **[GNU General Public License v3.0](LICENSE)**.

В проекте используется [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) под лицензией GPL-3.0. Среди других основных библиотек: OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (опциональный резервный движок), JavaFX, Coil (Android) и Media3 (Android).

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:7F5AF0,100:2CB67D&height=120&section=footer" width="100%" alt="">
