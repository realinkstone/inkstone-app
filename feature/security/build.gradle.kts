plugins {
    id("boundless.kmp.library")
}

// The locks of the app: App Lock (the gate that keeps anyone from opening it), Parental Controls (what a handed over app hides and
// when it reads) and Source Safety (what the outward surfaces show and when incognito turns on). The PIN of a lock lives in the
// secret store, the settings in the preferences; this module joins them with the clock and the device's own authentication.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.preferences)
            api(projects.core.security)
            api(projects.data.content)
            api(projects.data.library)
            api(projects.data.sources)
            api(libs.lifecycle.viewmodel)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(projects.data.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
