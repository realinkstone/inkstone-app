import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * Shared setup for the Windows desktop application (ADR 0019): Kotlin on the JVM, the Compose compiler and Compose Multiplatform,
 * the serialization plugin, strict compiler settings and the formatting gate. The module build file adds its dependencies and the
 * packaging of the installer.
 */
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
    id("boundless.formatting")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

composeCompiler {
    // Strong skipping is on by default; the conf declares the domain types stable so a screen's parameters skip, as on Android.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

// A failing test prints its message, so a failure on a runner can be read from its log.
tasks.withType<Test>().configureEach {
    useJUnit()
    // The UI tests draw offscreen. Headless keeps AWT from putting a Java icon in the Dock and taking focus from the developer's app.
    systemProperty("java.awt.headless", "true")
    jvmArgs("-Dapple.awt.UIElement=true")
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
