package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.desktop.platform.BrowserLocator
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * The agent every check and every plain request presents. It is Chrome's reduced form, with the minor parts zero, which is what a
 * current Chromium sends by itself, and it is set on every page so the browser and the app's own requests present the same one: a
 * Cloudflare clearance cookie is bound to it.
 */
internal object ChromiumAgent {
    fun of(major: Int): String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"

    /** The client hints that go with the agent, so a site that asks for them is told the same thing as the header says. */
    fun metadata(major: Int): JsonObject =
        buildJsonObject {
            put("brands", brands(major.toString()))
            put("fullVersionList", brands("$major.0.0.0"))
            put("fullVersion", "$major.0.0.0")
            put("platform", "Windows")
            put("platformVersion", "10.0.0")
            put("architecture", "x86")
            put("model", "")
            put("mobile", false)
            put("bitness", "64")
            put("wow64", false)
        }

    private fun brands(version: String): JsonArray =
        JsonArray(
            listOf("Chromium" to version, "Google Chrome" to version, "Not.A/Brand" to "99").map { (brand, number) ->
                buildJsonObject {
                    put("brand", brand)
                    put("version", number)
                }
            },
        )
}

/**
 * The Microsoft Edge or Google Chrome of this PC, which the web view host drives through the DevTools protocol in place of a
 * browser of its own. Every Windows 10 and 11 install has Edge, so nothing is carried or downloaded for it.
 */
internal class SystemBrowser(
    val executable: Path,
    val major: Int,
    /** What to call it in a line of help. */
    val name: String,
) {
    val userAgent: String get() = ChromiumAgent.of(major)

    companion object {
        /** The Chromium major the optional browser component carries, used when an install does not say which one it is. */
        val FALLBACK_MAJOR: Int get() = WebViewPackage.CHROMIUM_MAJOR

        /** The first browser [locator] finds, or null when the PC has neither Edge nor Chrome. */
        fun locate(
            locator: BrowserLocator = BrowserLocator(),
            folders: (Path) -> List<String> = ::folderNamesIn,
        ): SystemBrowser? {
            val found = locator.find() ?: return null
            val executable = Paths.get(found)
            val major = majorOf(executable.parent?.let(folders).orEmpty()) ?: FALLBACK_MAJOR
            val file = executable.fileName.toString().lowercase()
            val name =
                when {
                    file.startsWith("msedge") -> "Microsoft Edge"
                    file.startsWith("chrome") -> "Google Chrome"
                    else -> executable.fileName.toString()
                }
            return SystemBrowser(executable, major, name)
        }

        /** The newest major among the version folders (`156.0.4314.50`) that sit beside the program, or null when there are none. */
        fun majorOf(folderNames: List<String>): Int? =
            folderNames
                .mapNotNull {
                    VERSION_FOLDER
                        .matchEntire(it)
                        ?.groupValues
                        ?.get(1)
                        ?.toIntOrNull()
                }.maxOrNull()

        private val VERSION_FOLDER = Regex("""(\d+)\.\d+\.\d+\.\d+""")

        private fun folderNamesIn(folder: Path): List<String> =
            runCatching {
                Files.list(folder).use { entries ->
                    entries
                        .filter { Files.isDirectory(it) }
                        .map { it.fileName.toString() }
                        .toList()
                }
            }.getOrDefault(emptyList())
    }
}
