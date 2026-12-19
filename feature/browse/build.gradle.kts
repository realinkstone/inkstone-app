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
            api(projects.data.sources)
            api(projects.data.content)
            implementation(projects.core.preferences)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
