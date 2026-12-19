plugins {
    id("boundless.kmp.serialization")
}

// The creator's moderation panel of boundless.moe, as the app reaches it: reports, held comments, the comment archive, who stands
// muted or banned, the moderation log and accounts, with every action the website's creator panel has. Contracts are public, the HTTP
// implementation is internal. Every call carries the creator's access token, which the caller gets per call and never holds.
kotlin {
    sourceSets {
        commonMain.dependencies {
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
