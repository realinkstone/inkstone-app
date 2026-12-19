plugins {
    id("boundless.kmp.library")
}

// Test doubles for the contracts of the data layer, so a feature module's tests use one fake of the installer or the source
// runtime instead of copying it. It sits beside core:testing but one layer up because it needs data contracts. Production
// code never depends on it.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.core.model)
            api(projects.core.preferences)
            api(projects.core.images)
            api(projects.core.tracing)
            api(projects.core.testing)
            api(projects.data.sources)
            api(projects.data.content)
            api(projects.data.library)
            api(projects.data.downloads)
            api(projects.data.backup)
            api(projects.data.reader)
            api(libs.kotlinx.coroutines.core)
        }
    }
}
