# Ftune для Android

Версия 1.0.1. Музыкальный плеер: поиск и загрузка треков, плейлисты, история, импорт из Spotify / Яндекс Музыки / SoundCloud / YouTube, экспорт и импорт библиотеки одним ZIP. Интерфейс на Jetpack Compose, воспроизведение через Media3.

Версия для ПК: проект `desktopftune` (Compose Desktop).

## Сборка
Нужны Android Studio (или JDK 17–21 + Android SDK) и доступ к Maven Central, Google и JitPack.

```
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug
./gradlew testDebugUnitTest      # юнит-тесты
```

Минимальная версия Android — 7.0 (API 24). Пакет и `applicationId`: `dev.ftune.player`.

## Документация
- `CHANGES_RU.md` — список изменений.
- `IMPORT_GUIDE_RU.md` — как работает импорт плейлистов.

Каждый пуш собирает проект в GitHub Actions (`.github/workflows/android.yml`), готовый debug-APK лежит в артефактах запуска.
