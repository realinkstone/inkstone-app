plugins {
    id("boundless.kmp.library")
}

// Joins the reader's content settings with the one fact that is not a setting, whether they are signed in, into the rules
// every screen resolves a title through.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.preferences)
            api(projects.data.library)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
        }
    }
}
