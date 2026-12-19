plugins {
    id("boundless.kmp.library")
    id("boundless.kmp.serialization")
}

// The backup and restore screens, the import flow and the automatic backup schedule.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.tracing)
            api(projects.core.preferences)
            api(projects.data.backup)
            api(projects.data.library)
            implementation(projects.data.local)
            api(projects.data.downloads)
            api(projects.data.sources)
            api(projects.data.reader)
            api(libs.lifecycle.viewmodel)
            implementation(libs.okio)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
