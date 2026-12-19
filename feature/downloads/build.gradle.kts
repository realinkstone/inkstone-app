plugins {
    id("boundless.kmp.library")
}

// The download engine and the Downloads screens: the queue that fetches chapters through the sources, the rules that hold it back,
// and the state holders of the Downloads and Download Queue pages.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(projects.core.preferences)
            api(projects.data.downloads)
            api(projects.data.content)
            api(projects.data.sources)
            api(projects.data.library)
            implementation(projects.data.local)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
            implementation(libs.okio)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
        jvmTest.dependencies {
            implementation(projects.core.database)
            implementation(projects.data.testing)
            implementation(libs.sqldelight.driver.jvm)
        }
    }
}
