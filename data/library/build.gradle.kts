plugins {
    id("boundless.kmp.serialization")
}

// The library: saved titles, categories, read marks, reading history and the update checks' state, over the one SQLite
// database. Contracts are public; the SQLDelight implementations are internal, so a screen only ever sees domain types.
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
            implementation(projects.data.testing)
            implementation(libs.sqldelight.driver.jvm)
        }
    }
}
