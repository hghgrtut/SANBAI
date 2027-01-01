import plugin.iosFramework

plugins {
    id("honest-sign-kmp-feature")
}

kotlin {
    android {
        namespace = "by.rowing.sanbaiteam.syncfeature"
        withHostTest {}
    }

    iosFramework("FeatureSync")

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:annotation"))
            implementation(project(":core:base"))
            implementation(project(":core:navigation"))
            implementation(project(":core:util"))
            implementation(project(":data:sync"))
            implementation(project(":uikit"))
            implementation(compose.components.resources)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "by.rowing.sanbaiteam.syncfeature.resources"
}