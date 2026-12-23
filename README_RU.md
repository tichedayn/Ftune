<div align="center">

# Ftune

**Твоя музыка. Твоя коллекция. Твои правила.**

Музыкальный плеер для компьютера и Android: поиск, скачивание, организация и перенос собственной музыкальной коллекции.

[Сайт](https://tichedayn.github.io/Ftune/) · [Последний релиз](../../releases/latest) · [Telegram](https://t.me/napisalgovna)

[![Telegram](https://img.shields.io/badge/Telegram-канал-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[**English**](README.md) | [Русский](README_RU.md)

</div>

---

## О проекте

Ftune — музыкальный плеер для **Windows, macOS, Linux и Android**. В нём объединены поиск и воспроизведение музыки, собственная медиатека, плейлисты и импорт коллекций.

Версии для компьютера и Android используют единый формат данных, поэтому медиатеку можно переносить между устройствами. Экспортируй коллекцию в один ZIP-архив и продолжай слушать музыку там, где удобно.

## Скриншоты

### Плеер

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

### Медиатека и поиск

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

## Возможности

- **Поиск, скачивание и воспроизведение музыки** — поиск по названию или ссылке, скачивание отдельных треков и целых подборок.
- **Собственная медиатека** — храни музыку в одном месте, добавляй локальные файлы и редактируй информацию о треках.
- **Плейлисты и история** — создавай плейлисты, добавляй обложки и возвращайся к недавно прослушанным трекам.
- **Импорт плейлистов** — YouTube, Spotify, SoundCloud, Яндекс Музыка и другие поддерживаемые источники.
- **Импорт файлов** — загрузка плейлистов из M3U, JSON, CSV и TXT.
- **Перенос коллекции** — экспорт медиатеки, плейлистов, истории и настроек в ZIP/JSON и перенос между компьютером и Android.
- **Настройки звука** — 10-полосный эквалайзер с пресетами и плавное переключение между треками. Настройки находятся в разделе **Настройки → Звук**; эквалайзер также доступен через меню с тремя точками в плеере.
- **Персонализация** — несколько тем оформления, светлый и тёмный режимы, русский и английский языки интерфейса.
- **Удобство на компьютере** — проверка обновлений и глобальные мультимедийные горячие клавиши.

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
