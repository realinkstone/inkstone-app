plugins {
    id("boundless.kmp.database")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.sqldelight.runtime)
            api(libs.sqldelight.coroutines)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.driver.android)
            implementation(libs.koin.android)
        }
        appleMain.dependencies { implementation(libs.sqldelight.driver.native) }
        jvmMain.dependencies { implementation(libs.sqldelight.driver.jvm) }
        jvmTest.dependencies { implementation(libs.sqldelight.driver.jvm) }
    }
}
