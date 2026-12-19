plugins {
    id("boundless.kmp.library")
}

// The tracing contract only. The tracers that write to Perfetto (androidx.tracing) and to Instruments (os_signpost) live
// in the apps, which install them over the silent default, so no platform tracing library reaches a shared module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.koin.core)
        }
    }
}
