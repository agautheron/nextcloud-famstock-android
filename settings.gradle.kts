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
    }
}

rootProject.name = "famstock-android"
include(":core")
// The Android app needs the Android SDK; `-PcoreOnly` builds and tests the
// platform-independent sync engine on any JVM.
if (!providers.gradleProperty("coreOnly").isPresent) {
    include(":app")
}
