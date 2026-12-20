plugins {
    id("boundless.android.app")
}

// The benchmark build type and the baseline profile wiring live in their own script, owned by the benchmark task.
apply(from = "benchmark.gradle.kts")

// The build to judge smoothness on a phone: the benchmark build (R8, not debuggable, debug signed) under the debug id, so it replaces
// the debug install with its data and never takes the real id. A debug build runs Compose several times slower, so frames dropped
// there say little. Built with :androidApp:assemblePreview.
android.buildTypes.create("preview") {
    initWith(android.buildTypes.getByName("benchmark"))
    applicationIdSuffix = ".debug"
    matchingFallbacks += "release"
}

android {
    // The package of the code and of the manifest's relative names stays; the id the stores and the phone know the app by is the
    // Flutter app's, which this app supersedes.
    namespace = "moe.boundless.kmp"

    defaultConfig {
        applicationId = "app.web.inkstone"
        versionCode = 2
        versionName = "0.1.1"
        // Whether this build installs its own updates. Only the GitHub APK build does (releaseDirect); the Play build sends the reader
        // to the Play listing, because Play does not allow an app to install its own update.
        buildConfigField("boolean", "SELF_UPDATE", "false")
    }
    buildTypes {
        // The GitHub APKs. The release build plus the permission and the code path that download and install the next APK, which the
        // Play bundle (the plain release build) must not carry. Built with :androidApp:assembleReleaseDirect.
        create("releaseDirect") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "SELF_UPDATE", "true")
        }
        // A debug build installs beside the Flutter app's own debug build (moe.boundless.debug, the same debug signature), which a plain
        // ".debug" would replace in place with all its data.
        debug {
            applicationIdSuffix = ".debug"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Inkstone is written in English. Six older translations cover about a fifth of the strings and Android shows English for
        // the rest, so a missing translation is a warning to work through, not a failed build.
        warning += "MissingTranslation"
        // Lint of AGP 9.4.1 crashes (findFirCompiledSymbol) when it reads a Kotlin script that build.gradle.kts applies with
        // apply(from = ...), and benchmark.gradle.kts is one. Only the checks that read Gradle scripts do it, so they are off
        // until a lint release parses applied scripts. Source, manifest and resource checks run as usual.
        disable +=
            listOf(
                "AccidentalOctal",
                "Aligned16KB",
                "AndroidGradlePluginVersion",
                "AnnotationProcessorOnCompilePath",
                "AppBundleLocaleChanges",
                "BomWithoutPlatform",
                "ByteOrderMark",
                "ChromeOsAbiSupport",
                "CoreLibDesugaringV1",
                "DataBindingWithoutKapt",
                "DevModeObsolete",
                "DuplicatePlatformClasses",
                "EasterEgg",
                "EditedTargetSdkVersion",
                "ExpiredTargetSdkVersion",
                "ExpiringTargetSdkVersion",
                "GlobalOptionInConsumerRules",
                "GradleCompatible",
                "GradleDependency",
                "GradleDeprecated",
                "GradleDeprecatedConfiguration",
                "GradleDynamicVersion",
                "GradleGetter",
                "GradleIdeError",
                "GradlePath",
                "GradlePluginVersion",
                "HighAppVersionCode",
                "InvalidFragmentVersionForActivityResult",
                "InstantAppDeprecation",
                "JavaPluginLanguageLevel",
                "JcenterRepositoryObsolete",
                "KaptUsageInsteadOfKsp",
                "KtxExtensionAvailable",
                "LifecycleAnnotationProcessorWithJava8",
                "MinSdkTooLow",
                "MissingResourcesProperties",
                "NewerVersionAvailable",
                "NotInterpolated",
                "NotShrinkingResources",
                "OldTargetApi",
                "OutdatedLibrary",
                "PlaySdkIndexDeprecated",
                "PlaySdkIndexGenericIssues",
                "PlaySdkIndexNonCompliant",
                "PlaySdkIndexVulnerability",
                "ProguardAndroidTxtUsage",
                "R8GradualApi",
                "RiskyLibrary",
                "SimilarGradleDependency",
                "StopShip",
                "StringShouldBeInt",
                "UseOfBundledGooglePlayServices",
                "UseTomlInstead",
                "WearSplashScreen",
                "WrongGradleMethod",
            )
    }
    testOptions {
        // Unit tests run on the JVM with the stub android.jar: a call into the framework returns a default instead of
        // throwing, so a test of pure logic is not broken by a log line.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.model)
    implementation(projects.core.network)
    implementation(projects.core.database)
    implementation(projects.core.preferences)
    implementation(projects.core.images)
    implementation(projects.core.tracing)
    implementation(projects.core.diagnostics)
    implementation(projects.core.js)
    implementation(projects.core.security)
    implementation(projects.core.webview)
    implementation(projects.data.sources)
    implementation(projects.data.content)
    implementation(projects.data.library)
    implementation(projects.data.reader)
    implementation(projects.data.backup)
    implementation(projects.feature.sources)
    implementation(projects.feature.browse)
    implementation(projects.feature.series)
    implementation(projects.feature.settings)
    implementation(projects.feature.library)
    implementation(projects.ui.app)
    implementation(projects.ui.inkstone)
    implementation(projects.feature.history)
    implementation(projects.feature.search)
    implementation(projects.feature.shell)
    implementation(projects.feature.reader)
    implementation(projects.feature.backup)
    implementation(projects.data.downloads)
    implementation(projects.data.tracking)
    implementation(projects.data.translation)
    implementation(projects.data.tts)
    implementation(projects.data.upscale)
    implementation(projects.feature.tracking)
    implementation(projects.feature.security)
    implementation(projects.feature.social)
    implementation(projects.feature.downloads)
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.window)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.play.services.auth)
    implementation(libs.androidx.media)
    // The neural voices: sherpa-onnx, fetched by scripts/fetch-sherpa-android.sh and not committed (about 37 MB).
    implementation(files("libs/sherpa-onnx.aar"))
    implementation(libs.coil.gif)
    implementation(libs.libarchive.android)
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.mlkit.text.japanese)
    implementation(libs.mlkit.text.korean)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.litert)
    implementation(libs.litert.gpu)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.tracing)
    implementation(libs.androidx.core.ktx)
    // The video player: ExoPlayer with HLS and DASH, the media session (notification, lock screen) and the video surface.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.recyclerview)
    testImplementation(projects.data.testing)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
