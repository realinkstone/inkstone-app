import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("boundless.kmp.library")
}

// Secrets (passwords, session tokens, login cookies) live behind SecretStore, never in SQLite or preferences.
kotlin {
    // The AES-GCM sealing is plain JCA with no Android class in it, so Android and the desktop share it once in jvmCommonMain.
    applyDefaultHierarchyTemplate {
        common {
            group("jvmCommon") {
                withJvm()
                // withAndroidTarget() does not match the Android library plugin's target, so match by platform.
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core.common)
            implementation(libs.koin.core)
            // The sealed file store reads and writes its one file through okio, so it is common code.
            implementation(libs.okio)
        }
        androidMain.dependencies { implementation(libs.koin.android) }
        // The desktop wraps its AES key with Windows DPAPI through JNA.
        getByName("jvmMain").dependencies { implementation(libs.jna.platform) }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
