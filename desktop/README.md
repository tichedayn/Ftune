# Ftune для ПК (Windows / macOS / Linux)

Версия 1.0.1. Ftune на Compose Desktop. Подробное описание, возможности и история версий — в [`README_PC_RU.md`](README_PC_RU.md), список изменений — в [`CHANGES_RU.md`](CHANGES_RU.md).

## Запуск и сборка
Нужен JDK 17–21.

```
./gradlew run                              # запустить
./gradlew packageDistributionForCurrentOS  # установщик для текущей ОС
```

Каждый пуш собирается в GitHub Actions на Windows, macOS и Linux (`.github/workflows/desktop.yml`), установщики лежат в артефактах запуска.
