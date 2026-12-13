package dev.ftune.player

import java.io.File

/** Где приложение хранит данные на ПК. */
object AppPaths {
    const val APP_NAME = "Ftune"

    private val home = File(System.getProperty("user.home") ?: ".")
    private val os = (System.getProperty("os.name") ?: "").lowercase()

    val dataDir: File = when {
        "win" in os -> File(System.getenv("APPDATA") ?: File(home, "AppData/Roaming").path, APP_NAME)
        "mac" in os -> File(home, "Library/Application Support/$APP_NAME")
        else -> File(System.getenv("XDG_DATA_HOME") ?: File(home, ".local/share").path, APP_NAME)
    }

    /** Библиотека: аудио + обложки (.jpg) + авторы (.txt). Аналог getExternalFilesDir(MUSIC) на Android. */
    val libraryDir: File = File(dataDir, "music").also { it.mkdirs() }

    /** Свои обложки плейлистов. */
    val groupCoversDir: File = File(dataDir, "playlist_covers")

    /** Настройки, плейлисты, «паспорта» треков. */
    val storeFile: File = File(dataDir, "library_store.json")

    /** Куда копировать при включённой настройке «Копировать в папку Музыка» (аналог Music/Ftune). */
    val systemMusicDir: File = File(home, "Music/Ftune")
}
