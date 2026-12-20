plugins {
    id("boundless.kmp.compose")
}

// The Inkstone app's screens, drawn with Ink, fed by the engine's feature view models. Android and desktop host the same
// InkstoneApp composable and give it their platform pieces through InkstoneHost.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.ui.ink)
            api(projects.feature.library)
            api(projects.feature.series)
            api(projects.feature.search)
            api(projects.feature.history)
            api(projects.feature.browse)
            api(projects.feature.sources)
            api(projects.feature.settings)
            api(projects.feature.reader)
            api(projects.feature.backup)
            api(projects.feature.downloads)
            api(projects.feature.shell)
            api(projects.feature.security)
            api(projects.data.sources)
            api(projects.core.images)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        // The lock screen drawn offscreen and driven by tag.
        jvmTest.dependencies {
            implementation(compose.desktop.uiTestJUnit4)
            implementation(compose.desktop.currentOs)
        }
    }
}
