import plugin.iosFramework

plugins {
    id("honest-sign-kmp-library")
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
}

kotlin {
    android {
        namespace = "by.rowing.sanbaiteam.data.sync"
        withHostTest {}
    }

    iosFramework("DataSync")

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:annotation"))
            implementation(project(":core:util"))
            implementation(project(":core:sync-api"))
            implementation(project(":data:local"))
            implementation(compose.runtime)
            api(compose.components.resources)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)
            implementation(libs.multiplatform.settings)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "by.rowing.sanbaiteam.data.sync.generated.resources"
}
