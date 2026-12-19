plugins {
    id("boundless.kmp.library")
}

// The error log: what the reader may need to report. It keeps the problems the app records through `ErrorLog` in a journal file that
// survives a relaunch and a crash, folds repeats into counted entries, and offers the entries to the Error Log page.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            implementation(libs.okio)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        androidMain.dependencies { implementation(libs.koin.android) }
    }
}
