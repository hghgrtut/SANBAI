plugins {
    id("honest-sign-kmp-library")
}

kotlin {
    android { namespace = "by.rowing.sanbaiteam.core.settings" }

    sourceSets {
        commonMain.dependencies {
            api(libs.multiplatform.settings)
            implementation(project(":core:annotation"))
            implementation(libs.koin.core)
        }
    }
}
