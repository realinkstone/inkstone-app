plugins {
    id("boundless.kmp.library")
}

// The tab shell: which tabs the reader sees, the sidebar and the tab bar, back, links and shortcuts, and the page that edits
// the layout. Its deepest edges are the layout and link rules of core/model; the data modules it uses are for the Continue
// Reading button and the Mac sidebar sections.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.core.common)
            api(projects.core.images)
            api(projects.core.tracing)
            api(projects.core.preferences)
            api(projects.data.sources)
            api(projects.data.content)
            api(projects.data.library)
            api(projects.data.tracking)
            api(libs.lifecycle.viewmodel)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.datetime)
            // The signed in reader's name, so a link to their own profile opens their Profile page.
            implementation(projects.data.account)
        }
        commonTest.dependencies {
            implementation(projects.data.testing)
        }
    }
}
