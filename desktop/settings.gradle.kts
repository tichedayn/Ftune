pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipeExtractor и его nanojson живут на JitPack (как и в Android-версии)
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "ftune-desktop"
