plugins {
    id("boundless.kmp.compose")
}

// The Mint design system (docs/MINT_MIGRATION.md): colours, type, motion and the components every screen is drawn with.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(compose.runtime)
            api(compose.foundation)
            api(compose.ui)
            api(compose.components.resources)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "moe.boundless.ui.mint.resources"
}
