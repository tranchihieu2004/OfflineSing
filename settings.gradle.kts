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

rootProject.name = "OfflineSing"
include(":app")
include(":core:data")
include(":core:playback")
include(":core:ui")
include(":feature:library")
include(":feature:player")
include(":separation")
