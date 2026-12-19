import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * A shared Compose module: one UI for Android, the desktop JVM app and iOS (docs/MINT_MIGRATION.md). Compose Multiplatform has no
 * macOS native target, so the Mac is served by the JVM build or an iOS host.
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("boundless.formatting")
}

val libs = versionCatalogs.named("libs")

kotlin {
    explicitApi()

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    compilerOptions {
        allWarningsAsErrors.set(true)
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "moe.boundless" + project.path.replace(":", ".").replace("-", "")
        compileSdk = 37
        minSdk = 26
        withHostTest {}
        androidResources { enable = true }
        compilations.configureEach {
            compileTaskProvider.configure { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
        }
    }
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
