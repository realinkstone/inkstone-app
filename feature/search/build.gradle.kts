plugins {
    id("boundless.kmp.library")
}

// The Search tab: one query asked of every installed source, the results grouped per source.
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
            api(projects.data.library)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
