package moe.boundless.kmp.reader.wiring

import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.data.library.libraryModule
import moe.boundless.data.reader.readerDataModule
import moe.boundless.feature.history.historyFeatureModule
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.kmp.appModules
import moe.boundless.kmp.reader.platform.androidReaderModule
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The list the composition root starts Koin with. The graph itself is resolved by the integration module's real graph test. */
class AppModulesTest {
    private val modules = appModules()

    private fun indexOf(module: org.koin.core.module.Module): Int = modules.indexOfFirst { it === module }

    @Test
    fun `the four reader modules are listed`() {
        for (module in listOf(readerPreferencesModule, readerDataModule, readerFeatureModule, androidReaderModule)) {
            assertTrue(indexOf(module) >= 0, "missing: $module")
        }
    }

    @Test
    fun `each reader module is listed once`() {
        for (module in listOf(readerPreferencesModule, readerDataModule, readerFeatureModule, androidReaderModule)) {
            assertEquals(1, modules.count { it === module })
        }
    }

    @Test
    fun `the reader modules come after the library modules`() {
        val library = maxOf(indexOf(libraryModule), indexOf(libraryFeatureModule), indexOf(historyFeatureModule))

        for (module in listOf(readerPreferencesModule, readerDataModule, readerFeatureModule, androidReaderModule)) {
            assertTrue(indexOf(module) > library, "listed before the library modules: $module")
        }
    }

    @Test
    fun `the Android seams come after the feature module so they replace its quiet defaults`() {
        assertTrue(indexOf(androidReaderModule) > indexOf(readerFeatureModule))
    }

    @Test
    fun `no module is listed twice`() {
        assertEquals(modules.size, modules.distinct().size)
    }

    @Test
    fun `the wiring strings carry the reader wiring prefix and none is defined twice`() {
        val root =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(File("src/main/res/values/strings_reader_wiring.xml"))
                .documentElement
        val nodes = root.getElementsByTagName("string")
        val names = List(nodes.length) { (nodes.item(it) as Element).getAttribute("name") }

        assertTrue(names.isNotEmpty())
        assertTrue(names.all { it.startsWith("reader_wiring_") }, "names: $names")
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the Reading row of the hub has its own tag`() {
        assertEquals("more_reading", ReaderWiringTags.MORE_READING)
    }
}
