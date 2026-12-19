/**
 * Formatting gate shared by every Kotlin module: ktlint through Spotless, driven by the root .editorconfig.
 * `./gradlew spotlessApply` fixes, `./gradlew spotlessCheck` (part of `check`) fails the build on drift.
 */
plugins {
    id("com.diffplug.spotless")
}

val ktlintVersion: String = versionCatalogs.named("libs").findVersion("ktlint").get().requiredVersion

spotless {
    kotlin {
        target("src/**/*.kt")
        targetExclude("**/build/**")
        ktlint(ktlintVersion)
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(ktlintVersion)
    }
}
