import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * One definition of "a shared Kotlin module": targets, strict compiler settings, explicit public API and the
 * test toolbox. Module build files only add their own dependencies.
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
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
        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }
    jvm {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.findLibrary("kotlinx-coroutines-test").get())
            implementation(libs.findLibrary("turbine").get())
        }
    }
}

// A failing test prints its message, so a failure on a runner can be read from its log.
tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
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
