import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}

group = "dev.ftune.player"
version = "1.0.11"

// JavaFX Media (встроенный проигрыватель mp3/m4a/wav): нативные библиотеки под текущую ОС
val fxVersion = "21.0.5"
val fxPlatform: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val arm = arch.contains("aarch64") || arch.contains("arm")
    when {
        "win" in os -> "win"
        "mac" in os -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")


    implementation("org.jsoup:jsoup:1.18.3")
    implementation("org.json:json:20240303")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")


    // Встроенное воспроизведение — ничего устанавливать не нужно
    for (m in listOf("base", "graphics", "media")) {
        implementation("org.openjfx:javafx-$m:$fxVersion:$fxPlatform")
    }
    implementation("com.googlecode.soundlibs:vorbisspi:1.0.3.3") // ogg vorbis
    implementation("org.jflac:jflac-codec:1.5.2")                 // flac
    implementation("net.jthink:jaudiotagger:3.0.1")               // теги и обложки своих треков
    implementation("com.github.kwhat:jnativehook:2.2.2")          // глобальные горячие клавиши
    implementation("net.java.dev.jna:jna:5.14.0")                 // цвет системного заголовка окна (DWM)

    // Необязательный запасной движок: используется, только если VLC установлен (webm/opus и т.п.)
    implementation("uk.co.caprica:vlcj:4.8.3")
}

compose.desktop {
    application {
        mainClass = "dev.ftune.player.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Ftune"
            packageVersion = project.version.toString()
            description = "Ftune music player"

            includeAllModules = true
            // сюда релизная сборка кладёт ffmpeg (windows/ffmpeg.exe) — он попадает во все установщики и portable zip
            appResourcesRootDir.set(project.layout.projectDirectory.dir("app-resources"))
            licenseFile.set(project.file("../LICENSE"))

            windows {
                iconFile.set(project.file("packaging/icon.ico"))
                menuGroup = "Ftune"
                upgradeUuid = "002C6F9B-9184-3427-AF3D-D1498C53A8E0"
                shortcut = true
                menu = true
                dirChooser = true
            }
            macOS {
                iconFile.set(project.file("packaging/icon.icns"))
            }
            linux {
                iconFile.set(project.file("packaging/icon.png"))
            }
        }
    }
}

kotlin.sourceSets.getByName("main").kotlin.srcDir("../shared/src/main/kotlin")
kotlin.sourceSets.getByName("test").kotlin.srcDir("../shared/src/test/kotlin")

tasks.processResources {
    val appVersion = project.version.toString()
    inputs.property("version", appVersion)
    filesMatching("version.properties") { expand("version" to appVersion) }
    // список «Что нового» читается из этих файлов
    from("..") { include("GLOBALCHANGES.md", "GLOBALCHANGES_RU.md") }
}
