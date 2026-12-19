import com.android.build.api.dsl.TestExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

// The Macrobenchmark module (ADR 0008, design sections 12 and 15): journeys that start the app, load a source and scroll
// it, measured on the `benchmark` build of :androidApp. Nothing here ships. How to run it is docs/performance/benchmarks.md.
plugins {
    id("boundless.formatting")
}

// The test plugin has no `plugins` entry on purpose. A versioned entry loads a second copy of the Android and Kotlin
// plugins next to the one the build logic carries, which Gradle warns about and which breaks the formatting plugin's
// shared build service in this module. Applying the formatting plugin first puts the build logic classpath, and the
// Android plugin with it, in scope.
apply(plugin = "com.android.test")

configure<TestExtension> {
    namespace = "moe.boundless.kmp.benchmark"
    compileSdk = 37
    defaultConfig {
        // Macrobenchmark needs API 28 (profile collection needs 33 on a device that is not rooted).
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The tested app is :androidApp. Its build types of the same names are the ones these two are matched with.
    targetProjectPath = ":androidApp"
    // The test APK instruments itself and drives the app from outside, which is what Macrobenchmark needs.
    experimentalProperties["android.experimental.self-instrumenting"] = true
    buildTypes {
        // Measures the release build: the app's `benchmark` type.
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        // Collects the baseline profile on the app's `nonMinifiedRelease` type, whose class names R8 has not changed.
        create("nonMinifiedRelease") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

extensions.configure<KotlinAndroidProjectExtension> {
    compilerOptions.allWarningsAsErrors.set(true)
}

dependencies {
    "implementation"(libs.androidx.benchmark.macro.junit4)
    "implementation"(libs.androidx.test.uiautomator)
    "implementation"(libs.androidx.test.ext.junit)
}
