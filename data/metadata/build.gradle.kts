plugins {
    id("boundless.kmp.serialization")
}

// What the databases know about a series: its score, status, years, genres, staff and links, read from MangaBaka and matched to the
// title by name. Contracts are public, the HTTP client and the parser are internal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            implementation(projects.core.network)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
