plugins {
    id("boundless.kmp.serialization")
}

// Community on boundless.moe: friends, guilds and the new boards, read and written through the app API. It never touches a table;
// every write is a server function. Contracts are public, the HTTP implementations are internal. Sign in comes in through the
// CommunityAuth contract, which the feature layer binds to the account, because a data module never uses another data module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            implementation(projects.core.network)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
