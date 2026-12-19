plugins {
    id("boundless.kmp.serialization")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            implementation(projects.core.network)
            implementation(projects.core.database)
            implementation(projects.core.js)
            implementation(projects.core.security)
            implementation(projects.core.webview)
            implementation(projects.core.preferences)
            implementation(projects.core.images)
            implementation(projects.data.content)
            implementation(projects.core.tracing)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.okio)
            implementation(libs.ksoup)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
        jvmTest.dependencies { implementation(projects.core.database) }
    }
}
