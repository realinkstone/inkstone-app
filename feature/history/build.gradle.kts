plugins {
    id("boundless.kmp.library")
}

// The History tab: sessions grouped by day, resume and removal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(projects.core.tracing)
            api(projects.core.preferences)
            api(projects.data.sources)
            api(projects.data.content)
            api(projects.data.downloads)
            api(projects.data.library)
            api(libs.lifecycle.viewmodel)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
