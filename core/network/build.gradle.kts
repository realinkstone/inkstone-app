import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("boundless.kmp.library")
}

kotlin {
    // Android and the JVM share one OkHttp client configuration, so it lives once in jvmCommonMain.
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
            api(libs.ktor.client.core)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
        }
        getByName("jvmCommonMain").dependencies { implementation(libs.ktor.client.okhttp) }
        appleMain.dependencies { implementation(libs.ktor.client.darwin) }
    }
}
