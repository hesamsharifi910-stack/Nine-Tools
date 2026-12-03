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
    }
}

rootProject.name = "Nine Tools"
include(":app")
include(":core:common")
include(":core:ui")
include(":core:storage")
include(":core:media")
include(":core:database")
include(":core:ai")
include(":feature:home")
include(":feature:images")
include(":feature:videos")
include(":feature:music")
include(":feature:apk")
include(":feature:pdf")
include(":feature:ai")
include(":feature:settings")
include(":feature:history")
include(":feature:about")
