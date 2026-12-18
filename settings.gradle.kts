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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "litube"
include(":app")
// Records Puretube's startup profile on an emulator; run by hand, see baselineprofile/README.md.
include(":baselineprofile")

// Our own copy of LiTube's MediaServiceCore (git subtree in mediaservicecore/, LiTube common module).
include(":mediaservicecore")
project(":mediaservicecore").projectDir = file("mediaservicecore")
project(":mediaservicecore").buildFileName = "puretube.gradle.kts"
