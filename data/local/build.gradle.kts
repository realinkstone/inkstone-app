plugins {
    id("boundless.kmp.library")
    id("boundless.kmp.serialization")
}

// Files the reader brings: comics from CBZ and image files, prose from EPUB, MOBI and plain text, read into the title and chapter
// shapes the sources already use. The formats are plain Kotlin over okio, so every platform reads them the same way.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.core.model)
            api(projects.data.sources)
            api(libs.okio)
            implementation(projects.core.database)
            implementation(projects.core.network)
            implementation(projects.data.downloads)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
        jvmTest.dependencies {
            implementation(projects.core.database)
            implementation(projects.data.testing)
            implementation(libs.sqldelight.driver.jvm)
        }
    }
}
