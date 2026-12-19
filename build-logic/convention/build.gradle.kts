plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.compose.compiler.gradlePlugin)
    implementation(libs.serialization.gradlePlugin)
    implementation(libs.android.gradlePlugin)
    implementation(libs.spotless.gradlePlugin)
    implementation(libs.sqldelight.gradlePlugin)
    implementation(libs.compose.multiplatform.gradlePlugin)
}
