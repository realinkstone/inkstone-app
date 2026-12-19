plugins {
    id("boundless.kmp.library")
}

// Test doubles for contracts that live in other modules, so a module's tests can use another module's fake without
// copying it. Production code never depends on this module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.core.js)
            api(projects.core.network)
            api(projects.core.security)
            api(libs.kotlinx.coroutines.core)
        }
        jvmMain.dependencies {
            implementation(libs.koin.core)
        }
    }
}
