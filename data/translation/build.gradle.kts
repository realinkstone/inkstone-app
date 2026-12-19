plugins {
    id("boundless.kmp.serialization")
}

// Live Translation: the seams the platforms fill (the recognizer, the offline translator, the language identifier), the cache of what
// they produced, and the services that turn a page or a chapter into a translation. Plain Kotlin over okio, so every platform runs the
// same rules; only reading text off an image and translating it is native (ML Kit on Android, Vision and Translation on Apple).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(projects.core.preferences)
            api(libs.okio)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
