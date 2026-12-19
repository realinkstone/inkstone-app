plugins {
    id("boundless.kmp.library")
}

// The comic and novel readers: opening a chapter, the page window, chapter navigation, progress, the chrome and the reading
// settings. Pure Kotlin over the source runtime and the library contracts; the pages themselves are drawn and decoded by each
// platform (ADR 0016, 0017). A feature never uses another feature, so the resume logic the Library and History holders carry is
// not shared here: this module only asks the position of the chapter it was opened with.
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
            api(projects.data.reader)
            api(projects.data.downloads)
            api(projects.data.tracking)
            api(projects.data.translation)
            api(projects.data.tts)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
