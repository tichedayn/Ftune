plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// «Что нового» в приложении — это раздел текущей версии из GLOBALCHANGES. Нет раздела — сборка падает.
fun whatsNew(file: String, version: String): String {
    val items = rootProject.file("../$file").readText().lines()
        .dropWhile { !it.startsWith("## [$version]") }
        .drop(1)
        .takeWhile { !it.startsWith("## ") }
        .filter { it.startsWith("- ") }
        .map { it.removePrefix("- ") }
    require(items.isNotEmpty()) { "$file: нет раздела для версии $version" }
    val escaped = items.joinToString("\\n") { it.replace("\\", "\\\\").replace("\"", "\\\"") }
    return "\"$escaped\""
}

android {
    namespace = "dev.ftune.player"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "dev.ftune.player"
        minSdk = 24
        targetSdk = 37
        versionCode = 118
        versionName = "1.0.18"
        buildConfigField("String", "WHATS_NEW_RU", whatsNew("GLOBALCHANGES_RU.md", versionName!!))
        buildConfigField("String", "WHATS_NEW_EN", whatsNew("GLOBALCHANGES.md", versionName!!))

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    packaging { jniLibs { useLegacyPackaging = true } }

    // Без переменной FTUNE_KEYSTORE релиз подписывается локальным debug.keystore,
    // то есть тем же ключом, что и обычные сборки на этом компьютере.
    fun env(name: String, default: String) = System.getenv(name)?.takeUnless { it.isBlank() } ?: default
    val keystorePath = env("FTUNE_KEYSTORE", "")
    signingConfigs {
        if (keystorePath.isNotEmpty()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = env("FTUNE_STORE_PASSWORD", "android")
                keyAlias = env("FTUNE_KEY_ALIAS", "androiddebugkey")
                keyPassword = env("FTUNE_KEY_PASSWORD", "android")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // Ужатие R8 выключено: без правил оно вырезало из NewPipe Extractor, jsoup и других библиотек
            // классы, которые вызываются через рефлексию, и релизный APK получался «битым» (около 5 МБ).
            // Если захотите включить — раскомментируйте блок и проверьте поиск, загрузку и импорт на устройстве.
            // Правила для NewPipe и остального уже лежат в src/main/keepRules/rules.keep.
            // optimization {
            //     enable = true
            //     packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            // }
        }
    }
    compileOptions {
        // NewPipeExtractor 0.27+ собран под Java 17
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    sourceSets {
        getByName("main") { kotlin.directories.add("../../shared/src/main/kotlin") }
        getByName("test") { kotlin.directories.add("../../shared/src/test/kotlin") }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // HTML parsing
    implementation("org.jsoup:jsoup:1.18.3")

    // JSON
    implementation("org.json:json:20240303")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
}
