package moe.boundless.kmp.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The arguments of a screen travel through the type safe route serialization, once from the button that navigated and again
 * after process death, so what goes in must come out. The framework decoder reads a `Bundle`, and the stub `android.jar` of a
 * plain JVM test returns nothing from one, so these tests pin what the decoder is built from instead: the serializer of each
 * route, its argument names and its values. The decoder itself runs on a device.
 */
class RoutesTest {
    private fun names(descriptor: SerialDescriptor): List<String> = List(descriptor.elementsCount) { descriptor.getElementName(it) }

    @Test
    fun `a source browse route has one argument named sourceId`() {
        assertEquals(listOf("sourceId"), names(SourceBrowseDest.serializer().descriptor))
    }

    @Test
    fun `a series route has the arguments sourceId then mangaId`() {
        assertEquals(listOf("sourceId", "mangaId"), names(SeriesDest.serializer().descriptor))
    }

    @Test
    fun `a repository catalog route has one argument named url`() {
        assertEquals(listOf("url"), names(RepoCatalogDest.serializer().descriptor))
    }

    @Test
    fun `a source settings route has one argument named sourceId`() {
        assertEquals(listOf("sourceId"), names(SourceSettingsDest.serializer().descriptor))
    }

    @Test
    fun `the Sources route has one optional argument named prefillRepoUrl`() {
        val descriptor = SourcesDest.serializer().descriptor

        assertEquals(listOf("prefillRepoUrl"), names(descriptor))
        assertEquals(true, descriptor.isElementOptional(0))
        assertEquals(true, descriptor.getElementDescriptor(0).isNullable)
    }

    @Test
    fun `a reader route has the arguments sourceId then mangaId then chapterId`() {
        assertEquals(listOf("sourceId", "mangaId", "chapterId"), names(ReaderDest.serializer().descriptor))
    }

    @Test
    fun `the Reading settings route has one optional argument named kind`() {
        val descriptor = ReadingSettingsDest.serializer().descriptor

        assertEquals(listOf("kind"), names(descriptor))
        assertEquals(true, descriptor.isElementOptional(0))
    }

    @Test
    fun `the tab scaffold and the pages without arguments have none`() {
        val routes =
            listOf(
                TabsDest.serializer(),
                CategoriesDest.serializer(),
                LibraryUpdatesDest.serializer(),
                NavigationSettingsDest.serializer(),
            )

        for (serializer in routes) {
            assertEquals(0, serializer.descriptor.elementsCount, serializer.descriptor.serialName)
        }
    }

    @Test
    fun `every route has a name of its own so no two routes match one destination`() {
        val serialNames =
            listOf(
                TabsDest.serializer(),
                SourceBrowseDest.serializer(),
                SeriesDest.serializer(),
                CategoriesDest.serializer(),
                LibraryUpdatesDest.serializer(),
                SourcesDest.serializer(),
                RepoCatalogDest.serializer(),
                SourceSettingsDest.serializer(),
                NavigationSettingsDest.serializer(),
                ReaderDest.serializer(),
                ReadingSettingsDest.serializer(),
            ).map { it.descriptor.serialName }

        assertEquals(serialNames.size, serialNames.toSet().size)
    }

    @Test
    fun `the pages without arguments decode from an empty handle`() {
        val handle = SavedStateHandle()

        assertEquals(TabsDest, handle.toRoute<TabsDest>())
        assertEquals(CategoriesDest, handle.toRoute<CategoriesDest>())
        assertEquals(LibraryUpdatesDest, handle.toRoute<LibraryUpdatesDest>())
        assertEquals(NavigationSettingsDest, handle.toRoute<NavigationSettingsDest>())
    }

    @Test
    fun `the Sources route decodes from an empty handle as the page without an address`() {
        assertEquals(SourcesDest(), SavedStateHandle().toRoute<SourcesDest>())
    }

    @Test
    fun `every route survives its own serializer`() {
        assertJsonRoundTrip(TabsDest)
        assertJsonRoundTrip(SourceBrowseDest("mangadex"))
        assertJsonRoundTrip(SeriesDest("mangadex", "m42"))
        assertJsonRoundTrip(CategoriesDest)
        assertJsonRoundTrip(LibraryUpdatesDest)
        assertJsonRoundTrip(RepoCatalogDest("https://boundless.moe/repo"))
        assertJsonRoundTrip(SourceSettingsDest("mangadex"))
        assertJsonRoundTrip(NavigationSettingsDest)
        assertJsonRoundTrip(ReaderDest("mangadex", "m42", "c1"))
        assertJsonRoundTrip(ReadingSettingsDest("Novels"))
    }

    @Test
    fun `the Sources route survives its serializer with and without an address`() {
        assertJsonRoundTrip(SourcesDest())
        assertJsonRoundTrip(SourcesDest(prefillRepoUrl = null))
        assertJsonRoundTrip(SourcesDest(prefillRepoUrl = "https://boundless.moe/repo?lang=en&sort=name#top"))
    }

    @Test
    fun `an address with a query and a fragment survives its serializer`() {
        assertJsonRoundTrip(RepoCatalogDest("https://boundless.moe/repo?lang=en&sort=name#top"))
    }

    @Test
    fun `ids with slashes percent signs and non Latin letters survive their serializer`() {
        assertJsonRoundTrip(SeriesDest(sourceId = "a/b%20c", mangaId = "漫画/第1話?x=1"))
        assertJsonRoundTrip(SourceBrowseDest("a/b%20c"))
        assertJsonRoundTrip(SourceSettingsDest("漫画"))
    }

    @Test
    fun `ids with slashes percent signs and non Latin letters survive the reader route`() {
        assertJsonRoundTrip(ReaderDest(sourceId = "a/b%20c", mangaId = "漫画/第1話?x=1", chapterId = "c#1 &2"))
    }

    @Test
    fun `a chapter becomes a reader route and back`() {
        val chapter = ChapterRef(SeriesRef(sourceId = "mangadex", mangaId = "m42"), chapterId = "c7")

        val dest = chapter.toDest()

        assertEquals(ReaderDest(sourceId = "mangadex", mangaId = "m42", chapterId = "c7"), dest)
        assertEquals(chapter, dest.toRef())
    }

    @Test
    fun `two chapters of one title are two reader routes`() {
        val series = SeriesRef("s", "a")

        assertNotEquals(ChapterRef(series, "c1").toDest(), ChapterRef(series, "c2").toDest())
    }

    @Test
    fun `a settings kind becomes a route and back`() {
        for (kind in ReadingSettingsKind.entries) assertEquals(kind, kind.toDest().toKind())
    }

    @Test
    fun `the settings route opens on Comics by default and for a name no kind has`() {
        assertEquals(ReadingSettingsKind.Comics, ReadingSettingsDest().toKind())
        assertEquals(ReadingSettingsKind.Comics, ReadingSettingsDest("Magazines").toKind())
    }

    @Test
    fun `a title becomes a series route and back`() {
        val series = SeriesRef(sourceId = "mangadex", mangaId = "m42")

        val dest = series.toDest()

        assertEquals(SeriesDest(sourceId = "mangadex", mangaId = "m42"), dest)
        assertEquals(series, dest.toRef())
    }

    @Test
    fun `two titles of one source are two routes`() {
        assertNotEquals(SeriesRef("s", "a").toDest(), SeriesRef("s", "b").toDest())
        assertNotEquals(SeriesRef("s", "a").toDest(), SeriesRef("t", "a").toDest())
    }

    @Test
    fun `the Sources page with an address is not the page without one`() {
        assertNotEquals(SourcesDest(), SourcesDest("https://boundless.moe/repo"))
        assertEquals(SourcesDest(), SourcesDest(null))
    }

    private inline fun <reified T : Any> assertJsonRoundTrip(route: T) {
        val serializer = serializer<T>()
        assertEquals(route, Json.decodeFromString(serializer, Json.encodeToString(serializer, route)))
    }
}
