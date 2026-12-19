plugins {
    id("boundless.kmp.library")
}

// The contract the UI layer implements to give the source engine a real browser. It is its own small module so that
// Swift can implement it from the shared framework without exporting all of data:sources.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            implementation(projects.core.model)
            implementation(libs.koin.core)
        }
    }
}
