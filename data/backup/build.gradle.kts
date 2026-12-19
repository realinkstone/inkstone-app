import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("boundless.kmp.serialization")
}

// Backup files, restore and the importers for other apps' backups. Contracts are public; the implementations are internal.
kotlin {
    // Android and the JVM run the same JCA cipher, so it lives once in jvmCommonMain.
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
            api(projects.core.model)
            api(projects.core.common)
            // BackupCipher takes okio paths, so every module that binds or fakes it needs okio on its compile classpath.
            api(libs.okio)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
        }
        jvmTest.dependencies {
            implementation(projects.core.database)
            implementation(projects.data.testing)
            implementation(libs.sqldelight.driver.jvm)
        }
    }
}
