import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi

/**
 * The Kotlin half of the iPhone app: Inkstone's Compose screens and the engine, linked into one static framework, InkstoneKit,
 * which the Xcode project in iosApp builds and embeds.
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("boundless.formatting")
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    compilerOptions {
        allWarningsAsErrors.set(true)
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "InkstoneKit"
            isStatic = true
        }
    }
}
