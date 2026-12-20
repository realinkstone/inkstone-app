import moe.boundless.buildlogic.SlimJar
import moe.boundless.buildlogic.SlimTarget
import moe.boundless.buildlogic.VerifyIcons
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.internal.os.OperatingSystem
import org.gradle.process.ExecOperations
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.security.MessageDigest

plugins {
    id("boundless.desktop.app")
}

// The version of the installer is the app's version with the build number as its third part, because an MSI upgrades only
// when the first three parts grow, and the build number is what grows with every release.
val appVersion = "0.1.1"
val appBuild = 194
val installerVersion = appVersion.split(".").take(2).joinToString(".") + ".$appBuild"

// The Mac app is the successor of the SwiftUI Mac app (same bundle id, same appcast), and Sparkle compares CFBundleVersion, so this
// number must stay above the last SwiftUI Mac build (lastSwiftUiMacBuild, 3.7.0 build 187). verifyMacBuild fails the
// check when it does not, and a Mac release after this one raises it by one, as the Windows build number grows.
val macBuild = 194
// macOS refuses a bundle version that starts with 0, so a 0.x build is 1.0.0 to the system; the app's own About keeps appVersion.
val macBundleVersion = if (appVersion.startsWith("0.")) "1.0.0" else appVersion

// CFBundleVersion of the last SwiftUI Mac release (3.7.0), whose app was removed.
val lastSwiftUiMacBuild = 187

// The Chromium of the optional browser component (docs/WINDOWS.md, "The browser"). The installer does not carry it: the app drives the
// Edge or Chrome of the PC, and a PC with neither downloads this one on first need, from the zip that webViewPackage makes for the release.
val jcefTag = "jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83"
val webviewChromium = Regex("chromium-([0-9.]+)").find(jcefTag)!!.groupValues[1]

// The version the running app reports (About, the user agent, error reports) is written from the two values above, so there is one place
// to change at a release.
val buildInfo by tasks.registering(WriteProperties::class) {
    destinationFile = layout.buildDirectory.file("generated/buildInfo/build-info.properties")
    property("version", appVersion)
    property("build", appBuild)
    property("macBuild", macBuild)
    property("webview", webviewChromium)
}

sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated/buildInfo")) }

// The Mac video engine: InkAV.swift built into one dylib for Apple silicon and Intel, shipped inside the jar under native/.
// It only builds on a Mac; elsewhere the player says video is not available yet.
val buildInkAv by tasks.registering(Exec::class) {
    val source = layout.projectDirectory.file("src/main/swift/InkAV.swift")
    val script = layout.projectDirectory.file("src/main/swift/build.sh")
    val out = layout.buildDirectory.file("generated/inkav/native/libinkav.dylib")
    inputs.files(source, script)
    outputs.file(out)
    onlyIf { OperatingSystem.current().isMacOsX }
    commandLine(
        script.asFile.absolutePath,
        source.asFile.absolutePath,
        out.get().asFile.absolutePath,
        temporaryDir.absolutePath,
    )
}

sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated/inkav")) }

tasks.named("processResources") { dependsOn(buildInkAv) }

tasks.named("processResources") { dependsOn(buildInfo) }

// The update of the SwiftUI app is offered only when the new build is higher, so a build that is not fails here and not in the field.
val verifyMacBuild by tasks.registering {
    group = "verification"
    description = "Fails when macBuild is not above the last SwiftUI Mac build."
    val build = macBuild
    val last = lastSwiftUiMacBuild
    doLast {
        check(build > last) {
            "macBuild $build must be above the last SwiftUI Mac build $last or Sparkle will not offer the update"
        }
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
    implementation(projects.data.local)
    implementation(projects.data.reader)
    implementation(projects.data.backup)
    implementation(projects.data.downloads)
    implementation(projects.data.tracking)
    implementation(projects.feature.sources)
    implementation(projects.feature.browse)
    implementation(projects.feature.series)
    implementation(projects.feature.settings)
    implementation(projects.feature.library)
    implementation(projects.feature.history)
    implementation(projects.feature.search)
    implementation(projects.feature.shell)
    implementation(projects.feature.reader)
    implementation(projects.feature.backup)
    implementation(projects.feature.downloads)
    implementation(projects.feature.tracking)
    implementation(projects.feature.security)
    implementation(projects.feature.social)
    implementation(projects.data.social)

    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(projects.ui.app)
    implementation(projects.ui.inkstone)
    implementation(projects.ui.ink)
    implementation(compose.material3)
    implementation(compose.components.uiToolingPreview)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation(compose.ui)
    implementation(compose.components.resources)
    implementation(libs.koin.core)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.kotlinx.coroutines.core)
    // Dispatchers.Main: the state holders launch on it, and nothing else on the classpath provides it.
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okio)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    // Draws the pages of an imported PDF (Local Files), as the platform PDF renderers do on Android and Apple.
    implementation("org.apache.pdfbox:pdfbox:3.0.5")

    testImplementation(projects.data.testing)
    testImplementation(compose.desktop.uiTestJUnit4)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

// The optional Chromium component (docs/WINDOWS.md, "The browser"). The web view host drives the Microsoft Edge or Google Chrome that
// every Windows 10 and 11 PC has, so the installer carries no browser. The Java side of JCEF stays an ordinary dependency (a few
// hundred kilobytes) because a PC with neither browser downloads the component and runs it through JCEF. The component's natives come
// from the Maven artifact as one archive inside a jar; the webViewPackage task unpacks and zips them for the release, and the zip is
// never part of the MSI. Only a Windows host can build it.
val bundlesBrowser = OperatingSystem.current().isWindows

abstract class UnpackBrowser : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val natives: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val bundle: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun unpack() {
        val archive = archives.zipTree(natives.singleFile).matching { include("*.tar.gz") }.singleFile
        files.sync {
            from(archives.tarTree(archives.gzip(archive))) {
                // Chromium's own menus and error pages. A site picks its language from the request, not from these files.
                exclude { it.relativePath.pathString.startsWith("locales/") && it.name != "en-US.pak" }
            }
            into(bundle)
        }
    }
}

/** Writes the line `<sha256>  <name>` of a file in the form `sha256sum` prints, which is what a release's SHA256SUMS.txt holds. */
abstract class WriteChecksum : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val file: RegularFileProperty

    @get:OutputFile
    abstract val sums: RegularFileProperty

    @TaskAction
    fun write() {
        val source = file.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        source.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        sums.get().asFile.writeText(digest.digest().joinToString("") { "%02x".format(it) } + "  " + source.name + "\n")
    }
}

val browserNatives by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    // OpenGL drawing is for windowless browsers, which the host does not use, so its libraries stay out.
    val jcefApi = dependencies.create("me.friwi:jcef-api:$jcefTag") as ExternalModuleDependency
    jcefApi.exclude(group = "me.friwi", module = "jogl-all")
    jcefApi.exclude(group = "me.friwi", module = "gluegen-rt")
    implementation(jcefApi)
    if (bundlesBrowser) browserNatives("me.friwi:jcef-natives-windows-amd64:$jcefTag")
}

if (bundlesBrowser) {
    val unpackBrowser by tasks.registering(UnpackBrowser::class) {
        natives.from(browserNatives)
        bundle = layout.buildDirectory.dir("browser/jcef")
    }
    // boundless-webview-<chromium>-windows-x64.zip and its checksum line, for the release page. Not part of the installer.
    val webViewPackage by tasks.registering(Zip::class) {
        group = "distribution"
        description = "Zips the optional Chromium component for the release, with its SHA-256 line in SHA256SUMS.txt."
        from(unpackBrowser.flatMap { it.bundle })
        archiveFileName = "boundless-webview-$webviewChromium-windows-x64.zip"
        destinationDirectory = layout.buildDirectory.dir("webview")
        isReproducibleFileOrder = true
        isPreserveFileTimestamps = false
    }
    val webViewChecksum by tasks.registering(WriteChecksum::class) {
        file = webViewPackage.flatMap { it.archiveFile }
        sums = layout.buildDirectory.file("webview/SHA256SUMS.txt")
    }
    // The probe drives the real component against a local site, so only a run that asks for it needs the files unpacked.
    if (providers.environmentVariable("BOUNDLESS_BROWSER_PROBE").orNull == "1") {
        tasks.withType<Test>().configureEach {
            val bundle = unpackBrowser.flatMap { it.bundle }
            dependsOn(unpackBrowser)
            doFirst { systemProperty("boundless.browser.dir", bundle.get().asFile.absolutePath) }
        }
    }
}

// The surface kit of the Android app (the theme and the painted glass components) that uses no Android API, compiled here from
// its source so the two looks cannot drift. The few pieces that touch the platform (the shadow mask, the artwork background, the
// resource strings) are left out or written again beside this module. A shared UI module replaces this once the Android app can
// move its kit without risk to a release.
val androidKit = rootProject.file("androidApp/src/main/kotlin/moe/boundless/kmp")
val sharedKit by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("generated/sharedKit/moe/boundless/kmp"))
    from(androidKit.resolve("ui/theme")) {
        include("PanelColorScheme.kt", "PanelShapes.kt", "PanelTypography.kt", "Dimens.kt", "PanelTheme.kt", "PreviewLooks.kt")
        into("ui/theme")
    }
    from(androidKit.resolve("ui/panel")) {
        exclude(
            "ShadowMask.kt",
            "AppBackground.kt",
            "PanelSheet.kt",
            "SectionEyebrow.kt",
            "PanelDialog.kt",
            "SettingsMenuRow.kt",
            "PanelTopBar.kt",
            "BrandArt.kt",
            "EdgeBlur.kt",
        )
        into("ui/panel")
    }
    from(androidKit.resolve("navigation")) {
        include("TabGlyph.kt")
        into("navigation")
    }
}

kotlin.sourceSets.main {
    kotlin.srcDir(layout.buildDirectory.dir("generated/sharedKit"))
}

tasks.named("compileKotlin") { dependsOn(sharedKit) }
tasks.matching { it.name.startsWith("spotless") || it.name.startsWith("runKtlint") }.configureEach { dependsOn(sharedKit) }

// The launcher config the installed app runs from: a Java option that jpackage mangled would not fail the build by itself.
// The app is Inkstone on every system. jpackage packs for the machine it runs on, so the host decides the layout.
val packagedName = "Inkstone"
// Where jpackage puts the launcher config: inside the bundle on a Mac, under lib on Linux, in the app folder on Windows.
val hostName = System.getProperty("os.name")
val appFolder =
    when {
        hostName.startsWith("Mac") -> "$packagedName.app/Contents/app"
        hostName.startsWith("Linux") -> "$packagedName/lib/app"
        else -> "$packagedName/app"
    }
val launcherConfig = layout.buildDirectory.file("compose/binaries/main/app/$appFolder/$packagedName.cfg")

tasks.matching { it.name == "createDistributable" }.configureEach {
    // A local, so the action holds the file and not the script, which the configuration cache cannot store.
    val config = launcherConfig
    doLast {
        val text = config.get().asFile.readText()
        check("java-options=-XX:ErrorFile=\$ROOTDIR/hs_err_%p.log" in text) {
            "the launcher config lost the crash file option: " + text.lines().filter { "ErrorFile" in it }
        }
    }
}

// The jars of the runtime class path lose what the packaged system (Windows x64, a Mac on Apple silicon or Linux x64) cannot use (the natives of other systems, the icons nothing draws),
// so the installer is smaller. The packager reads this class path, so it packs the slim jars; the test class path is not changed.
// The icons that stay are the ones the compiled classes of the app name, so the transform reads the compile output.
val slimmed = Attribute.of("moe.boundless.slimmed", Boolean::class.javaObjectType)
val appClassFiles = files(layout.buildDirectory.dir("classes/kotlin/main")) { builtBy("compileKotlin") }

dependencies {
    attributesSchema { attribute(slimmed) }
    artifactTypes.getByName("jar") { attributes.attribute(slimmed, false) }
    registerTransform(SlimJar::class) {
        from.attribute(slimmed, false).attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "jar")
        to.attribute(slimmed, true).attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "jar")
        parameters {
            appClasses.from(appClassFiles)
            target.set(SlimTarget.ofHost(System.getProperty("os.name")).name)
        }
    }
}

configurations.named("runtimeClasspath") { attributes.attribute(slimmed, true) }

val verifyIcons by tasks.registering(VerifyIcons::class) {
    classpath.from(configurations.named("runtimeClasspath"))
    appClasses.from(appClassFiles)
}

tasks.matching { it.name in setOf("createDistributable", "packageMsi", "packageExe") }.configureEach { dependsOn(verifyIcons) }
tasks.matching { it.name.contains("Dmg") || it.name.contains("Distributable") }.configureEach { dependsOn(verifyMacBuild) }

tasks.named("check") { dependsOn(verifyIcons, verifyMacBuild) }

// The runtime image is made with jlink's own compression (the zip plugin, level 2): the modules file shrinks from 47 MB to 22 MB on disk.
// The setting is internal to the Compose plugin, so it is reached by its name; a plugin that renames it only costs the smaller image.
tasks.matching { it.name == "createRuntimeImage" }.configureEach {
    runCatching {
        val getter = javaClass.methods.first { it.name == "getCompressionLevel\$compose" }
        val levels =
            Class.forName(
                "org.jetbrains.compose.desktop.application.internal.RuntimeCompressionLevel",
                true,
                javaClass.classLoader,
            )
        val zip = levels.enumConstants.first { (it as Enum<*>).name == "ZIP" }

        @Suppress("UNCHECKED_CAST")
        (getter.invoke(this) as Property<Any>).set(zip)
    }
}

// The MSI's own pages, for anyone who opens the MSI itself instead of Inkstone Setup, carry the Inkstone art of desktopApp/windows:
// msi-dialog.bmp on the first and last page and msi-banner.bmp along the top of the others (render-msi-bitmaps.sh draws them).
// jpackage would read them from a main.wxs in its resource folder, but the Compose task empties that folder right before jpackage runs,
// and a second --resource-dir in freeArgs loses to the Compose one, which comes later on the command line. So the finished MSI is
// changed instead: WiX keeps the two pictures in the MSI's Binary table, and brand-msi.ps1 swaps those two streams and reads them
// back. Only a Windows host makes an MSI, so only there. The EXE of packageExe wraps an MSI of its own and keeps the plain pictures.
interface InjectedExec {
    @get:Inject
    val exec: ExecOperations
}

if (OperatingSystem.current().isWindows) {
    val brandScript = layout.projectDirectory.file("windows/brand-msi.ps1")
    val brandBanner = layout.projectDirectory.file("windows/msi-banner.bmp")
    val brandDialog = layout.projectDirectory.file("windows/msi-dialog.bmp")
    val injected = objects.newInstance<InjectedExec>()
    tasks.withType<AbstractJPackageTask>().matching { it.name in setOf("packageMsi", "packageReleaseMsi") }.configureEach {
        inputs.files(brandScript, brandBanner, brandDialog).withPathSensitivity(PathSensitivity.NONE).withPropertyName("msiBranding")
        val out = destinationDir
        val script = brandScript.asFile
        val banner = brandBanner.asFile
        val dialog = brandDialog.asFile
        doLast {
            val msis =
                out
                    .get()
                    .asFile
                    .listFiles { f -> f.name.endsWith(".msi") }
                    .orEmpty()
            check(msis.isNotEmpty()) { "no MSI to brand in " + out.get().asFile }
            for (msi in msis) {
                // The MSI installs the same without the art, so a failure here is a warning and not a failed release.
                val result =
                    injected.exec.exec {
                        isIgnoreExitValue = true
                        commandLine(
                            "powershell.exe",
                            "-NoProfile",
                            "-NonInteractive",
                            "-ExecutionPolicy",
                            "Bypass",
                            "-File",
                            script.absolutePath,
                            "-Msi",
                            msi.absolutePath,
                            "-Banner",
                            banner.absolutePath,
                            "-Dialog",
                            dialog.absolutePath,
                        )
                    }
                if (result.exitValue != 0) logger.warn("warning: ${msi.name} keeps the plain WiX pictures, brand-msi.ps1 failed")
            }
        }
    }
}

// A run of the app over in-memory Community repositories, for looking at the pages with no server. It uses the test classpath, where
// the fixtures live, so a shipped build has none of them. Point BOUNDLESS_DATA_DIR at a scratch folder: this must never see a real library.
tasks.register<JavaExec>("runCommunityFixtures") {
    group = "verification"
    description = "Runs the app over fake Community repositories. Debug only. Set BOUNDLESS_DATA_DIR to a scratch folder."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "app.web.inkstone.MainKt"
    systemProperty("boundless.community.fixtures", "1")
    doFirst {
        val dir = System.getenv("BOUNDLESS_DATA_DIR")
        require(!dir.isNullOrBlank()) { "Set BOUNDLESS_DATA_DIR to a scratch folder first." }
    }
}

compose.desktop {
    application {
        mainClass = "app.web.inkstone.MainKt"

        // The JVM options of the installed app: a short start, a bounded heap, and the native access Skia and JNA need.
        // The window follows the display scale of the monitor it is on (125 percent, 150 percent), so text and covers stay sharp.
        jvmArgs +=
            listOf(
                "-Xms64m",
                "-Xmx1g",
                "-XX:+UseG1GC",
                "-Dfile.encoding=UTF-8",
                "-Dsun.java2d.dpiaware=true",
                "-Dapple.awt.application.appearance=system",
            )

        // A crash in native code (a graphics driver) leaves hs_err_<pid>.log. The jpackage launcher expands only $APPDIR, $BINDIR and
        // $ROOTDIR, not environment variables, and the data folder is not the install folder (Programs\Reader against Boundless), so
        // the file goes beside the launcher, where the folder exists, and the app moves it into the data folder's logs at the next start
        // and keeps the last five. jpackage reads a backslash in a Java option as an escape and drops it, so the path has a forward
        // slash, which Windows accepts; checkLauncherConfig below reads the generated config because the option once lost its slashes
        // without a word. No heap dump and no minidump: a reader's heap is large.
        jvmArgs += listOf("-XX:ErrorFile=\$ROOTDIR/hs_err_%p.log", "-XX:-HeapDumpOnOutOfMemoryError", "-XX:-CreateCoredumpOnCrash")
        // On a Mac the Dock and the menu bar say Inkstone, also for a run from Gradle, not the name of the main class.
        if (OperatingSystem.current().isMacOsX) jvmArgs += listOf("-Xdock:name=Inkstone", "-Dapple.awt.application.name=Inkstone")

        nativeDistributions {
            // jpackage makes the installer of the machine it runs on: the MSI and EXE on Windows, the DMG on a Mac, the DEB on Linux.
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg, TargetFormat.Deb)
            // Files that ship beside the app, read at run time from compose.application.resources.dir. The Windows build puts
            // libmpv-2.dll in build/appResources/windows (see .github/workflows/builds.yml); Linux uses the system's libmpv.
            appResourcesRootDir.set(layout.buildDirectory.dir("appResources"))
            packageName = packagedName
            packageVersion = installerVersion
            description = "Comics, novels and anime from the Inkstone extension registry."
            vendor = "Inkstone"
            copyright = "Inkstone, GPL-3.0"
            // The modules the installed runtime needs beyond the base: SQLite's JDBC driver loads through java.sql, the HTTP client
            // through java.net.http, the secret store through JNA's native access, the data folder through java.management.
            modules(
                "java.sql",
                "java.net.http",
                // The relay a TV fetches a stream through when the stream needs the source's headers.
                "jdk.httpserver",
                "jdk.unsupported",
                "java.management",
                "java.naming",
                "java.instrument",
                "jdk.crypto.ec",
                "java.logging",
            )

            // No file associations: Inkstone reads from its extensions, not from files on disk.

            windows {
                iconFile.set(project.file("src/main/resources/icon.ico"))
                menuGroup = "Inkstone"
                menu = true
                shortcut = true
                // Not a console program: the launcher opens no black window.
                console = false
                // A per user install needs no administrator, and the app updates itself into the user's folder.
                perUserInstall = true
                // Under %LOCALAPPDATA%\Programs, apart from the library in %LOCALAPPDATA%\Inkstone, as Inkstone Setup installs it.
                installationPath = "Programs\\Inkstone"
                dirChooser = true
                // Never change: it is what makes a newer installer replace an older one instead of installing beside it.
                upgradeUuid = "70f9d809-84c6-45aa-917c-3a6d71089c5b"
            }
            macOS {
                iconFile.set(project.file("mac/Inkstone.icns"))
                // Inkstone's id: its website, inkstone.web.app, read backwards.
                bundleID = "app.web.inkstone"
                dockName = "Inkstone"
                // The marketing version and the build Sparkle compares (CFBundleShortVersionString, CFBundleVersion).
                packageVersion = macBundleVersion
                packageBuildVersion = macBuild.toString()
                dmgPackageVersion = macBundleVersion
                dmgPackageBuildVersion = macBuild.toString()
                // The appcast's own floor and the Apple silicon the JDK of the build runs on.
                minimumSystemVersion = "14.0"
                appCategory = "public.app-category.entertainment"
                // The hardened runtime of a notarized build (see mac/Desktop.entitlements). Signing itself is package_mac_desktop.sh.
                entitlementsFile.set(project.file("mac/Desktop.entitlements"))
                runtimeEntitlementsFile.set(project.file("mac/Desktop.entitlements"))
                // inkstone:// links open the app.
                infoPlist {
                    extraKeysRawXml =
                        """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Inkstone looks for TVs and media players on your network to play video on them.</string>
                        <key>CFBundleURLTypes</key>
                        <array>
                            <dict>
                                <key>CFBundleURLName</key>
                                <string>app.web.inkstone</string>
                                <key>CFBundleURLSchemes</key>
                                <array><string>inkstone</string></array>
                            </dict>
                        </array>
                        """.trimIndent()
                }
            }
        }

        buildTypes.release.proguard {
            // The shared modules, Koin and the serializers are reached by reflection and by name, so the release build does not shrink.
            isEnabled.set(false)
        }
    }
}
