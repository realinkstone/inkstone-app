plugins {
    id("boundless.kmp.serialization")
}

// The comment room of a title on boundless.moe: the thread behind a series and the comments in it, read signed out. Posting, votes,
// reactions and moderation wait for the account slice. Contracts are public, the HTTP implementation is internal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            implementation(projects.core.network)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
