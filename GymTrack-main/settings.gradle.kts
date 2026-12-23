pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven("https://storage.googleapis.com/download.flutter.io")
    }
}

rootProject.name = "GymTrack"
include(":app")

// Flutter module (add-to-app)
val flutterInclude = File(settingsDir, "gym_flutter/.android/include_flutter.groovy")
require(flutterInclude.exists()) { "Run 'flutter pub get' inside gym_flutter first, then sync Gradle again." }
apply(from = flutterInclude)
