plugins {
    id("boundless.kmp.library")
}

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
            api(projects.data.downloads)
            implementation(projects.data.comments)
            implementation(projects.data.account)
            api(projects.data.metadata)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
