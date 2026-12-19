import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("boundless.kmp.library")
    id("boundless.js.bundles")
}

jsBundles {
    packageName.set("moe.boundless.core.js.bundles")
    bundle("Cheerio", "bundles/cheerio.slim.js")
    bundle("CryptoJs", "bundles/cryptojs.slim.js")
}

kotlin {
    // Android and the JVM run the same QuickJS code, so it lives once in jvmCommonMain.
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
        }
        commonTest.dependencies {
            implementation(libs.okio)
        }
        // QuickJS on Android and the JVM. Apple uses the system JavaScriptCore, so this stays out of commonMain.
        getByName("jvmCommonMain").dependencies { implementation(libs.quickjs.kt) }
    }
}
