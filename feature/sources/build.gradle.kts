plugins {
    id("boundless.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.preferences)
            api(projects.core.images)
            api(projects.core.tracing)
            api(projects.data.sources)
            api(projects.data.content)
            api(projects.core.webview)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
            // The library only, no plugin: a multi select is stored as JSON text that the source's own script parses.
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
