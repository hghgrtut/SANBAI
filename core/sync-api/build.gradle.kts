plugins {
    id("honest-sign-kmp-library")
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
}

kotlin {
    jvm()

    android { namespace = "by.rowing.sanbaiteam.sync.api" }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:annotation"))
            implementation(libs.kotlinx.serialization.json)
        }
    }
}