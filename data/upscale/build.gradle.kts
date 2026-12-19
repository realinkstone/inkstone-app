plugins {
    id("boundless.kmp.serialization")
}

// AI upscaling (Real-ESRGAN, the anime x2 model): the tiling that cuts an image into the model's 256 px squares and puts the answers back, the
// queue that decides what is upscaled next, the benchmark that says whether a device keeps up with reading, and the cache of the results.
// Plain Kotlin over okio, so every platform runs the same rules; only reading and writing a picture and running one tile of the model are
// native (LiteRT on Android, Core ML on Apple).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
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
