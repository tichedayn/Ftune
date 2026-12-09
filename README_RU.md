# Ftune

**Русский** | [English](README.md)

[![Telegram](https://img.shields.io/badge/Telegram-канал-26A5E4?logo=telegram&logoColor=white)](https://t.me/napisalgovna)

Музыкальный плеер с поиском и загрузкой треков, плейлистами и импортом коллекций. Две версии с общим форматом данных:

| Папка | Что это | Технологии |
|---|---|---|
| [`desktop/`](desktop) | Windows / macOS / Linux | Kotlin, Compose Desktop, JavaFX Media, JavaSound |
| [`android/`](android) | Android 7.0+ (minSdk 24) | Kotlin, Jetpack Compose, Media3 |

Библиотека, плейлисты, история и настройки экспортируются в ZIP/JSON и переносятся между версиями в обе стороны.

## Возможности
- Поиск и загрузка треков, очередь загрузок.
- Библиотека с поиском и сортировкой, плейлисты (обложка из 1–4 треков), история прослушиваний.
- Импорт плейлистов по ссылке (YouTube, Spotify, SoundCloud, Яндекс Музыка и др.), из M3U, JSON, CSV.
- Свои треки с устройства: исполнитель и обложка берутся из тегов, редактирование названия/исполнителя/обложки.
- Экспорт и импорт всей библиотеки одним ZIP.
- Только ПК: трей, настраиваемые горячие клавиши (в окне и глобальные, по умолчанию выключены), свой заголовок окна, тёмная тема.

Подробнее: [описание ПК-версии](docs/DESKTOP_RU.md), [руководство по импорту](docs/IMPORT_GUIDE_RU.md), журналы изменений: [ПК](docs/CHANGES_desktop_RU.md), [Android](docs/CHANGES_android_RU.md).

## Сборка

### ПК (JDK 17–21)
```bash
cd desktop
./gradlew run                 # запуск (Windows: gradlew run)
./gradlew packageExe          # установщик; также packageMsi / packageDmg / packageDeb
```
Установщик собирается на той ОС, для которой он нужен. Для `.exe` / `.msi` на Windows требуется WiX Toolset 3.x. Готовые файлы: `desktop/build/compose/binaries/main/`.

Релиз на GitHub собирается автоматически при отправке тега:
```bash
git tag v1.0.0 && git push origin v1.0.0
```

### Android
Откройте папку `android/` в Android Studio (нужна свежая версия: в проекте `compileSdk 37`) и запустите конфигурацию `app`.

## Важно: ответственность пользователя
Приложение умеет находить и скачивать аудио с сторонних сервисов и разбирать их публичные страницы. Это может нарушать условия использования этих сервисов и авторские права в вашей стране. Скачивайте только то, на что у вас есть право, и используйте приложение на свою ответственность. Проект не связан ни с одним из этих сервисов и не распространяет защищённый контент. Из-за этого приложение не подходит для публикации в Google Play и Microsoft Store.

## Новости и связь
Обновления, релизы и обратная связь: [t.me/napisalgovna](https://t.me/napisalgovna). Баги и пожелания можно также оставлять в [Issues](../../issues).

## Лицензия
[GNU GPL v3](LICENSE). Проект использует [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0), поэтому и сам распространяется под GPL-3.0. Другие основные библиотеки: OkHttp, Jsoup, org.json, JAudiotagger, JNativeHook, vlcj (необязательный запасной движок), JavaFX, Coil (Android), Media3 (Android).
