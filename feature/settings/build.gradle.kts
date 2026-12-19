plugins {
    id("boundless.kmp.serialization")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.preferences)
            api(projects.core.network)
            api(projects.core.tracing)
            api(projects.core.diagnostics)
            api(projects.data.sources)
            api(projects.data.local)
            api(projects.data.servers)
            api(projects.data.downloads)
            api(projects.data.library)
            api(projects.data.content)
            api(projects.data.account)
            api(projects.data.moderation)
            api(projects.data.translation)
            api(projects.data.upscale)
            api(projects.data.tts)
            implementation(libs.kotlinx.serialization.json)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
