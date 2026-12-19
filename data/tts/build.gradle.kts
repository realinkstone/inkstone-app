plugins {
    id("boundless.kmp.library")
}

// Read aloud: the engine contracts, the listen controller that makes speech ahead of the sentence playing, and the voice catalog.
// The engines themselves (system voices, sherpa-onnx) are platform code that implements these contracts.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
        }
    }
}
