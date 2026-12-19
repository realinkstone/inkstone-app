plugins {
    id("boundless.kmp.library")
}

// Tracking: the service that joins the tracker adapters, the reader's accounts on the Boundless Server and the read marks, and the
// state holders of the Tracking page and of a title's tracking card.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.data.tracking)
            api(projects.data.account)
            api(projects.data.library)
            api(projects.data.sources)
            api(libs.lifecycle.viewmodel)
            implementation(projects.core.preferences)
            implementation(projects.core.security)
            implementation(projects.core.network)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
