/**
 * The Apple-only umbrella module that builds the framework the iOS and macOS apps link. It has no Android or JVM
 * target: those platforms use the feature modules directly.
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    // For the shared Mint screens the iOS app hosts.
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("boundless.formatting")
}

kotlin {
    explicitApi()
    compilerOptions { allWarningsAsErrors.set(true) }

    iosArm64()
    iosSimulatorArm64()
    macosArm64()
}

// A test binary on a Mac is not sandboxed, so its Application Support is the developer's own, where an installed Boundless keeps its
// library and its logs. The tests of a module get a home of their own, emptied before each run.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeHostTest>().configureEach {
    val home = layout.buildDirectory.dir("test-home")
    environment("CFFIXED_USER_HOME", home.get().asFile.absolutePath)
    doFirst {
        home.get().asFile.deleteRecursively()
        home.get().asFile.mkdirs()
    }
}
