import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("boundless.kmp.serialization")
}

// The reader's own servers (Komga now; OPDS, Kavita and Suwayomi later): the saved addresses, their logins in the secret store, a source
// client per server, two way reading progress and the trust of a self signed certificate. Everything runs from the device straight to
// the server the reader hosts. Nothing here talks to ours.
kotlin {
    // Android and the JVM share one OkHttp configuration for the pinned certificate, so it lives once in jvmCommonMain.
    applyDefaultHierarchyTemplate {
        common {
            group("jvmCommon") {
                withJvm()
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            api(projects.core.model)
            api(projects.data.sources)
            api(libs.kotlinx.coroutines.core)
            implementation(projects.core.network)
            implementation(projects.core.security)
            implementation(projects.data.library)
            implementation(libs.ktor.client.core)
            implementation(libs.ksoup)
            implementation(libs.datastore.preferences.core)
            implementation(libs.okio)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.ktor.client.mock)
        }
        // The opt in tests that run against real servers open books with the real resolver.
        jvmTest.dependencies { implementation(projects.data.local) }
        getByName("jvmCommonMain").dependencies { implementation(libs.ktor.client.okhttp) }
        appleMain.dependencies { implementation(libs.ktor.client.darwin) }
    }
}
