plugins {
    id("boundless.kmp.library")
}

// Community: the state holders of friends, guilds and the new boards. The data comes from data/social; the account is reached
// only to hand its token over. Pure Kotlin, no UI toolkit.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.data.social)
            api(libs.lifecycle.viewmodel)
            implementation(projects.data.account)
            api(projects.data.content)
            api(projects.data.library)
            api(projects.data.sources)
            implementation(libs.datastore.preferences.core)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(projects.core.network)
            implementation(projects.data.testing)
        }
    }
}
