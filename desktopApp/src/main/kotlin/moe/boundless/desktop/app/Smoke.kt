package moe.boundless.desktop.app

import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.security.SecretStore
import moe.boundless.desktop.platform.DesktopHttp
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.webview.BrowserSelfCheck
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.feature.settings.appearance.LookService
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import java.nio.file.Files
import java.util.Base64
import kotlin.io.path.deleteRecursively
import kotlin.time.Duration.Companion.seconds

/**
 * `Boundless --smoke`: starts the object graph over a throwaway folder and uses what the installed runtime has to provide, with no
 * window: the database, the secret store, the JavaScript engine, the picture decoder, the HTTP client, the look service and the
 * browser (which does open a window, out of sight, and reads a page in it). It is how an installed build shows that its trimmed
 * runtime has every module and native library the app needs. The report goes to the console and to `smoke.txt` in the data folder;
 * the exit code is 0 only when every check passed.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal object Smoke {
    private const val BOOK_EMOJI = 0x1F4D6
    private const val ONE_PIXEL_PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAwS2OUAAAAABJRU5ErkJggg=="

    /** Runs every check and writes the report to [report]. True when all of them passed. */
    fun run(report: Appendable): Boolean {
        val root = Files.createTempDirectory("boundless-smoke")
        val results = mutableListOf<Pair<String, String?>>()

        fun step(
            name: String,
            body: () -> String,
        ) {
            val failure =
                try {
                    report.appendLine("ok   $name: ${body()}")
                    null
                } catch (e: Throwable) {
                    report.appendLine("FAIL $name: ${e::class.simpleName}: ${e.message}")
                    e.message ?: e::class.simpleName
                }
            results += name to failure
        }

        val store = ViewModelStore()
        try {
            report.appendLine("Reader ${DesktopBuild.VERSION} (${DesktopBuild.NUMBER}) smoke check")
            report.appendLine(
                "Java ${System.getProperty("java.version")} on ${System.getProperty("os.name")} ${System.getProperty("os.arch")}",
            )
            val koin = startDesktopGraph(DesktopPaths(root.resolve("Boundless")), desktopReportHeader())
            step("graph") { "started" }
            step("database") {
                val factory = viewModelFactory { addInitializer(LibraryViewModel::class) { koin.get() } }
                val library = ViewModelProvider.create(store, factory)[LibraryViewModel::class]
                val ready = runBlocking { withTimeout(60.seconds) { library.state.first { it.phase != LibraryPhase.Loading } } }
                check(ready.phase == LibraryPhase.Ready) { "the library phase is ${ready.phase}" }
                "library opens, ${ready.totalTitles} titles"
            }
            step("secrets") {
                val secrets = koin.get<SecretStore>()
                runBlocking {
                    check(secrets.put("smoke/key", "value") is Outcome.Success) { "put failed" }
                    check(secrets.get("smoke/key") == Outcome.Success<String?>("value")) { "the value did not come back" }
                    secrets.remove("smoke/key")
                }
                "sealed and read back"
            }
            step("javascript") {
                val factory = koin.get<JsRuntimeFactory>()
                val answer =
                    runBlocking {
                        val runtime = (factory.create() as? Outcome.Success)?.value ?: error("the engine did not start")
                        try {
                            (runtime.evaluate("1 + 41") as? Outcome.Success)?.value
                        } finally {
                            runtime.close()
                        }
                    }
                check(answer == "42") { "1 + 41 gave $answer" }
                "QuickJS answers 42"
            }
            step("pictures") {
                val image = Image.makeFromEncoded(Base64.getDecoder().decode(ONE_PIXEL_PNG))
                check(image.width == 1 && image.height == 1) { "the picture decoded to ${image.width} by ${image.height}" }
                image.toComposeImageBitmap()
                "Skia decodes a PNG"
            }
            step("fonts") {
                // Windows draws emoji from Segoe UI Emoji by font fallback; a broken font setup would show boxes.
                val emoji = FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.NORMAL, arrayOf("en"), BOOK_EMOJI)
                if (HostOs.current == HostOs.Windows) check(emoji != null) { "no font draws an emoji" }
                "emoji from ${emoji?.familyName ?: "the host has no emoji font"}"
            }
            step("network") { "HTTP client ${DesktopHttp.client().version()}" }
            step("look") {
                val look = koin.get<LookService>()
                look.start(LookPlatform.Windows)
                "resolved ${look.look.value.tier} glass, dark ${look.look.value.dark}"
            }
            step("browser") { BrowserSelfCheck.run(root.resolve("Boundless").resolve("browser")) }
            store.clear()
            koin.close()
        } catch (e: Throwable) {
            report.appendLine("FAIL start: ${e::class.simpleName}: ${e.message}")
            results += "start" to (e.message ?: "failed")
        } finally {
            runCatching { root.deleteRecursively() }
        }
        val failed = results.count { it.second != null }
        report.appendLine(if (failed == 0) "All ${results.size} checks passed." else "$failed of ${results.size} checks failed.")
        return failed == 0
    }
}
