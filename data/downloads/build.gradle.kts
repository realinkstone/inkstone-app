plugins {
    id("boundless.kmp.serialization")
}

// The download queue's records, the files of saved chapters and the contracts the reader, the library and the series page read.
// The engine that moves bytes joins this with the sources, so it lives in feature/downloads. Contracts are public; the
// implementations are internal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(libs.okio)
            implementation(projects.core.database)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        jvmTest.dependencies {
            implementation(projects.core.database)
            implementation(projects.data.testing)
            implementation(libs.sqldelight.driver.jvm)
        }
    }
}
