plugins {
    id("boundless.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
        }
    }
}
