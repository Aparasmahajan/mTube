pluginManagement {
    includeBuild("build-logic")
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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipeExtractor is published through JitPack (Phase 1).
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\..*") }
        }
    }
}

rootProject.name = "uTube"

include(":app-video")
include(":app-music")

include(":core:data")
include(":core:download")
include(":core:extractor")
include(":core:integrations")
include(":core:network")
include(":core:player")
include(":core:testing")
include(":core:ui")

include(":feature:home")
include(":feature:search")
include(":feature:watch")
include(":feature:channel")
include(":feature:subscriptions")
include(":feature:library")
include(":feature:downloads")
include(":feature:settings")
include(":feature:shorts")
include(":feature:music-home")
include(":feature:music-player")
include(":feature:lyrics")
include(":feature:albums-artists")
