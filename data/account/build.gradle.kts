plugins {
    id("boundless.kmp.serialization")
}

// The reader's account on boundless.moe: signing in with the Boundless Server's auth, keeping the session in the secret store, the
// profile behind it. Contracts are public, the HTTP and storage implementations are internal.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.data.content)
            api(projects.data.library)
            api(projects.data.sources)
            api(projects.core.model)
            implementation(projects.core.network)
            implementation(projects.core.security)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(projects.data.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
