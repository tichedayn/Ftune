# Ftune

**Русский** | [English](README.md)

[![Telegram](https://img.shields.io/badge/Telegram-канал-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)

Музыкальный плеер с поиском и загрузкой треков, плейлистами и импортом коллекций. Две версии с общим форматом данных:

| Папка | Что это | Технологии |
|---|---|---|
| [`desktop/`](desktop) | Windows / macOS / Linux | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Android 7.0+ (minSdk 24) | Kotlin, Jetpack Compose, Media3 |
| [`shared/`](shared) | Общий код обеих версий | Kotlin |

Библиотека, плейлисты, история и настройки экспортируются в ZIP/JSON и переносятся между версиями в обе стороны.

## Скачать
Готовые сборки лежат на странице [Releases](../../releases).

## Возможности
- Поиск, загрузка и прослушивание музыки.
- Библиотека, плейлисты и история прослушиваний.
- Импорт плейлистов по ссылке (YouTube, Spotify, SoundCloud, Яндекс Музыка и др.) и из файлов M3U, JSON, CSV, TXT.
- Добавление своих треков и редактирование информации о них.
- Перенос всей библиотеки одним ZIP.
- Эквалайзер (10 полос, пресеты) — в меню «три точки» в плеере; кроссфейд треков — в Настройки → «Звук».
- Темы оформления, русский и английский языки, проверка обновлений.

История версий: [GLOBALCHANGES_RU.md](GLOBALCHANGES_RU.md).

## Сборка

### ПК (JDK 17–21)
```bash
cd desktop
./gradlew run                 # запуск (Windows: gradlew run)
./gradlew packageMsi          # .msi; также packageDmg / packageDeb
./gradlew createDistributable # папка приложения для Setup .exe на Windows
```
Установщик собирается на той ОС, для которой он нужен. Для `.msi` на Windows требуется WiX Toolset 3.x. Тёмный Setup `.exe` собирается из папки приложения в Inno Setup 6.6+: `iscc /DAppVersion=1.0.6 desktop/packaging/ftune.iss` (см. `.github/workflows/desktop-release.yml`). Готовые файлы: `desktop/build/compose/binaries/main/`.

### Android
Откройте папку `android/` в Android Studio (нужна свежая версия: в проекте `compileSdk 37`) и запустите конфигурацию `app`.

## Важно: ответственность пользователя
Приложение умеет находить и скачивать аудио с сторонних сервисов и разбирать их публичные страницы. Это может нарушать условия использования этих сервисов и авторские права в вашей стране. Скачивайте только то, на что у вас есть право, и используйте приложение на свою ответственность. Проект не связан ни с одним из этих сервисов и не распространяет защищённый контент. Из-за этого приложение не подходит для публикации в Google Play и Microsoft Store.

## Новости и связь
Обновления, релизы и обратная связь: [t.me/napisalgovna](https://t.me/napisalgovna). Баги и пожелания можно также оставлять в [Issues](../../issues).

## Лицензия
[GNU GPL v3](LICENSE). Проект использует [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0), поэтому и сам распространяется под GPL-3.0. Другие основные библиотеки: OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (необязательный запасной движок), JavaFX, Coil (Android), Media3 (Android).
