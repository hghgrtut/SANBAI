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
    includeBuild("gradle/plugins")
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SANBAI Team"
include(":app")
include(":shared")
include(":uikit")
include(":server")
include(":core:util")
include(":core:annotation")
include(":core:navigation")
include(":core:base")
include(":core:file")
include(":core:settings")
include(":core:sync-api")
include(":data:local")
include(":data:backup")
include(":data:sync")
include(":detekt")
include(":feature:calculator")
include(":feature:athlete")
include(":feature:training")
include(":feature:settings")
include(":feature:sync")