plugins {
    id("boundless.kmp.library")
}

// The Library tab, the category screens and the library update check. The update check lives here because it joins the
// library data with the sources data, which no data module may do (design section 11).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(projects.core.tracing)
            api(projects.core.preferences)
            api(projects.data.sources)
            api(projects.data.downloads)
            api(projects.data.content)
            api(projects.data.library)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
