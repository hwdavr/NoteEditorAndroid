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
        maven("https://jitpack.io") {
            content { includeGroup("com.github.gregcockroft") }
        }
    }
}

rootProject.name = "NotesTakingApp"
include(":app")
include(":detekt-rules")
project(":detekt-rules").projectDir = file("harness/detekt-rules")
