plugins {
    id("boundless.kmp.compose")
}

// The screens every platform draws, in the Mint look (docs/MINT_MIGRATION.md). Each takes its state and sends its events, so Android,
// the desktop app and iOS host the same composable around their own state holder.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.ui.mint)
            api(projects.feature.library)
            api(projects.feature.series)
            api(projects.feature.tracking)
            api(projects.feature.reader)
            api(projects.feature.search)
            api(projects.feature.history)
            api(projects.feature.browse)
            api(projects.feature.sources)
            api(projects.feature.social)
            api(projects.feature.downloads)
            api(projects.feature.settings)
            api(projects.feature.shell)
            api(projects.feature.security)
            api(projects.feature.backup)
            implementation(libs.kotlinx.coroutines.core)
            implementation(compose.components.resources)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        // The Mint pages drawn offscreen and driven by tag, so a regression in a page fails here, not on a phone.
        jvmTest.dependencies {
            implementation(compose.desktop.uiTestJUnit4)
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.resources {
    publicResClass = false
    packageOfResClass = "moe.boundless.ui.app.resources"
}
