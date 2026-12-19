plugins {
    id("boundless.kmp.compose")
}

// Ink: Inkstone's own design system (paper and sumi, the vermilion seal, Instrument Serif). Shares nothing with Mint.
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
    packageOfResClass = "app.inkstone.ui.ink.resources"
}
