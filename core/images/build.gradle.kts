plugins {
    id("boundless.kmp.library")
}

// The contract between a screen's image reference and each platform's image loader. No bytes pass through this module:
// it only describes the request, ADR 0011.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.core.model)
            implementation(libs.koin.core)
        }
    }
}
