plugins {
    id("boundless.kmp.serialization")
}

// The seven trackers as HTTP adapters: AniList, MyAnimeList, Kitsu, Shikimori, Bangumi, MangaUpdates and MangaBaka. An adapter only
// talks to its tracker with a token it is given; accounts, links and the Boundless Server live elsewhere. Contracts are public; the
// adapters are internal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(libs.okio)
            api(projects.core.security)
            implementation(projects.core.network)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
