package moe.boundless.desktop.webview

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.desktop.platform.HostOs
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * The optional Chromium of the app's own: a folder with libcef, the JCEF library and the helper process. It is not in the installer.
 * A PC with Microsoft Edge or Google Chrome drives that browser instead; one with neither downloads this folder as
 * [WebViewPackage] on the first page it needs, into [COMPONENT_FOLDER] of the data folder's `webview` folder (`WebViewDownload`).
 * The same folder is what the `webViewPackage` task of `desktopApp/build.gradle.kts` zips for the release.
 */
internal class BrowserBundle private constructor(
    val directory: Path,
    /** The major version of Chromium, such as 152. */
    val chromiumMajor: Int,
) {
    /** The agent every check and every plain request presents, set on the browser so the two cannot differ. */
    val userAgent: String = ChromiumAgent.of(chromiumMajor)

    companion object {
        /** Names a folder to use instead of the downloaded one, for tests and for running a build from the sources. */
        const val DIRECTORY_PROPERTY = "boundless.browser.dir"

        /** The name of the folder the component is unpacked into. */
        const val COMPONENT_FOLDER = "jcef"

        private val REQUIRED = listOf("libcef.dll", "jcef.dll", "chrome_elf.dll", "jcef_helper.exe", "build_meta.json")
        private val CHROMIUM = Regex("""chromium-(\d+)\.""")

        /** The bundle named by the property, else the one in [installedFolder]; null when the host is not Windows or there is none. */
        fun locate(
            property: (String) -> String? = System::getProperty,
            installedFolder: Path? = null,
        ): BrowserBundle? {
            if (HostOs.current != HostOs.Windows) return null
            val named = property(DIRECTORY_PROPERTY)?.takeIf { it.isNotBlank() }?.let(Paths::get)
            return listOfNotNull(named, installedFolder).firstNotNullOfOrNull(::open)
        }

        /** The bundle in [directory], or null when a file of it is missing or it does not say which Chromium it is. */
        fun open(directory: Path): BrowserBundle? {
            if (REQUIRED.any { !Files.isRegularFile(directory.resolve(it)) }) return null
            val tag =
                runCatching {
                    Json
                        .parseToJsonElement(Files.readString(directory.resolve("build_meta.json")))
                        .jsonObject["release_tag"]
                        ?.jsonPrimitive
                        ?.content
                }.getOrNull() ?: return null
            val major =
                CHROMIUM
                    .find(tag)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull() ?: return null
            return BrowserBundle(directory, major)
        }
    }
}
