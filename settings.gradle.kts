pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // Some of Artemis's streaming dependencies are only published on JitPack.
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "PocketHubStream"
include(":app", ":core", ":stream")
