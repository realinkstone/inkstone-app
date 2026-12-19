import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * Shared setup for the Android application: SDK levels, Java target, the Compose compiler and the serialization plugin
 * that Navigation Compose's type safe routes need.
 */
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("boundless.formatting")
}

composeCompiler {
    // Strong skipping is on by default; the conf declares the domain types stable so a screen's parameters skip (ADR 0008).
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
    // A trace marker and a source information call per composable cost frames in a debug build, where they are on by default.
    // Layout Inspector and composition tracing are the only readers, and neither is used here.
    includeTraceMarkers.set(false)
    includeSourceInformation.set(false)
}

// Compose reports cost build time and are a side effect of a compile, not a task output, so they are written only when
// asked for: ./gradlew ... -PcomposeReports=true puts the reports in build/compose/reports and the metrics in
// build/compose/metrics, which scripts/check-compose-stability.sh reads. The extension's own reportsDestination is not used
// because every compilation of the module writes the same file names there, and the unit test compile that follows the
// app's would overwrite its report with an empty one. So the options go to the app's compilations only. Such a compile
// always runs and is never restored from the build cache, because a skipped or cached compile writes no report.
if (providers.gradleProperty("composeReports").orNull == "true") {
    val composeDir = layout.buildDirectory.dir("compose").get().asFile
    tasks.withType<KotlinCompile>().configureEach {
        if (!name.contains("Test")) {
            val composePlugin = "plugin:androidx.compose.compiler.plugins.kotlin"
            compilerOptions.freeCompilerArgs.addAll(
                "-P",
                "$composePlugin:reportsDestination=$composeDir/reports",
                "-P",
                "$composePlugin:metricsDestination=$composeDir/metrics/$name",
            )
            outputs.upToDateWhen { false }
            outputs.doNotCacheIf("Compose reports are written as a side effect of the compile") { true }
        }
    }
}

android {
    compileSdk = 37
    defaultConfig {
        minSdk = 26
        targetSdk = 36
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}
