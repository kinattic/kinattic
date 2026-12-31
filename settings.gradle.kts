// -PjvmOnly=true builds just the pure Kotlin modules (no Android SDK or Google Maven needed).
val jvmOnly = providers.gradleProperty("jvmOnly").orNull == "true"
// -PmavenMirror=https://... swaps Maven Central for a mirror.
val mavenMirror = providers.gradleProperty("mavenMirror").orNull

fun RepositoryHandler.standard(includePluginPortal: Boolean = false) {
    if (!jvmOnly) google()
    if (mavenMirror != null) maven(mavenMirror) else mavenCentral()
    if (includePluginPortal) gradlePluginPortal()
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Repositories for the root buildscript classpath (Kotlin and Android Gradle plugins).
gradle.beforeProject {
    if (this == rootProject) buildscript.repositories.standard(includePluginPortal = true)
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories.standard()
}

rootProject.name = "FitTrack"

include(":plugin-api")
include(":content")
include(":shared:core")
include(":plugins:smarttrainer:core")
include(":plugins:nutrition:core")
include(":plugin-kit")
include(":insights")
include(":plugins:homegym:core")
include(":plugins:scale:core")
include(":plugins:planner:core")
include(":plugins:run:core")
include(":plugins:bikeride:core")
include(":shared:fit")
include(":plugins:watches")

if (!jvmOnly) {
    include(":ui")
    include(":shared:android")
    include(":plugins:smarttrainer:android")
    include(":plugins:nutrition:android")
    include(":plugins:homegym:android")
    include(":plugins:scale:android")
    include(":plugins:planner:android")
    include(":plugins:healthconnect:android")
    include(":plugins:phone:android")
    include(":plugins:run:android")
    include(":plugins:bikeride:android")
    include(":plugins:sensors:android")
    include(":app")
}
