package moe.boundless.integration.reader

import moe.boundless.core.model.reader.NovelFont
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the novel faces of both apps against the fourteen `NovelFont` entries: the system face needs no file, and each of the
 * other thirteen has one font file in the Android resources (not counting the family XML that names it) and one in the Apple
 * folder. A face added to the enum without its files, or a file left behind by a face that was dropped, fails here and not as a
 * missing font on a device, where the reader would quietly fall back to the system face.
 */
class NovelFontFilesTest {
    private val bundled = NovelFont.entries.filter { it.family != null }

    @Test
    fun `the enum has fourteen entries the system face and thirteen bundled ones`() {
        assertEquals(14, NovelFont.entries.size)
        assertEquals(13, bundled.size)
        assertEquals(listOf(NovelFont.System), NovelFont.entries.filter { it.family == null })
    }

    @Test
    fun `the Android app bundles one regular font file for each bundled face`() {
        val files = fontFiles(androidFonts()) { it.name.startsWith("novel_") && it.name.contains("_regular.") }

        assertEquals(bundled.size, files.size, "the novel font files of the Android app: ${files.map { it.name }}")
        for (font in bundled) {
            val stem =
                "novel_" +
                    font.family!!
                        .removePrefix("Novel ")
                        .lowercase()
                        .replace(' ', '_') + "_regular"
            assertTrue(files.any { it.name.substringBeforeLast('.') == stem }, "${font.name} has no $stem file")
        }
    }

    @Test
    fun `the Android family files are the ones that name the fonts and are not counted as fonts`() {
        val families =
            Files.list(androidFonts()).use { list ->
                list.filter { it.extension == "xml" && it.name.startsWith("novel_") }.toList()
            }

        assertEquals(bundled.size, families.size, "the family files of the Android app: ${families.map { it.name }}")
        assertTrue(families.none { it.extension in FONT_TYPES })
    }

    @Test
    fun `the Apple app bundles one font file for each bundled face`() {
        val files = fontFiles(appleFonts()) { true }

        assertEquals(bundled.size, files.size, "the novel font files of the Apple app: ${files.map { it.name }}")
    }

    private fun fontFiles(
        folder: Path,
        keep: (Path) -> Boolean,
    ): List<Path> = Files.list(folder).use { list -> list.filter { it.extension in FONT_TYPES && keep(it) }.sorted().toList() }

    private fun androidFonts(): Path = existing(root().resolve("androidApp/src/main/res/font"))

    private fun appleFonts(): Path = existing(root().resolve("apple/Shared/Sources/Features/Reader/Novel/Fonts"))

    private fun existing(folder: Path): Path {
        assertTrue(folder.exists(), "$folder is missing")
        return folder
    }

    // A Gradle test runs in the module's folder, so the repository is the nearest folder above with the settings file.
    private fun root(): Path {
        var folder: Path? = Path.of("").toAbsolutePath()
        while (folder != null && !folder.resolve("settings.gradle.kts").exists()) folder = folder.parent
        return requireNotNull(folder) { "the repository root was not found above ${Path.of("").toAbsolutePath()}" }
    }

    private companion object {
        val FONT_TYPES = setOf("ttf", "otf")
    }
}
