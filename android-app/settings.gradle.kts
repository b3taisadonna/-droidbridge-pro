pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // libadb-android (ADB client library for Android) is published via JitPack
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "DroidBridgePro"
include(":app")
