plugins {
    id("boundless.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(libs.datastore.preferences.core)
            implementation(libs.okio)
            api(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        androidMain.dependencies { implementation(libs.koin.android) }
    }
}
