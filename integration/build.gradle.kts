plugins {
    id("boundless.kmp.library")
}

// Tests that need every layer at once: the Koin graph of the screens and the end to end flows over the real data layer
// and real QuickJS. No production code lives here and nothing depends on this module.
kotlin {
    sourceSets {
        jvmTest.dependencies {
            implementation(projects.core.common)
            implementation(projects.core.model)
            implementation(projects.core.preferences)
            implementation(projects.core.images)
            implementation(projects.core.tracing)
            implementation(projects.core.testing)
            implementation(projects.core.webview)
            implementation(projects.core.js)
            implementation(projects.core.network)
            implementation(projects.core.database)
            implementation(projects.core.security)
            implementation(projects.data.sources)
            implementation(projects.data.content)
            implementation(projects.data.library)
            implementation(projects.data.backup)
            implementation(projects.data.reader)
            implementation(projects.data.testing)
            implementation(projects.feature.sources)
            implementation(projects.feature.browse)
            implementation(projects.feature.series)
            implementation(projects.feature.settings)
            implementation(projects.feature.library)
            implementation(projects.feature.history)
            implementation(projects.feature.backup)
            implementation(projects.feature.search)
            implementation(projects.feature.reader)
            implementation(projects.feature.shell)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.okio)
        }
    }
}
