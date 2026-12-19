plugins {
    id("boundless.kmp.library")
}

// The reader's own storage: the notes, highlights and bookmarks of the novel reader over the one SQLite database. The read
// marks and the reading history the readers write are the library's (data/library), so the reader never owns a copy of them.
// Contracts are public, the SQLDelight implementation is internal, so a screen only ever sees domain types.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            implementation(projects.core.database)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        jvmTest.dependencies {
            implementation(projects.core.database)
            implementation(libs.sqldelight.driver.jvm)
            implementation(projects.core.testing)
            implementation(projects.data.testing)
            implementation(libs.turbine)
        }
    }
}
