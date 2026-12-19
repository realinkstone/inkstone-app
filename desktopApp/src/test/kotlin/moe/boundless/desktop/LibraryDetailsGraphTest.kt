package moe.boundless.desktop

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.TitleOverrideStore
import moe.boundless.core.preferences.setDetails
import moe.boundless.core.preferences.setStarred
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.library.BookmarkedTitles
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.LocalImageFiles
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.details.CoverPicture
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import org.koin.core.Koin
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The stores behind starred chapters, Edit Details and custom covers, resolved from the production graph over a real folder: the
 * stars reach the Library filter, the title and rating are kept, and a picked picture lands where the shared code keeps covers and
 * is a file the image loader of the window can read.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlin.io.path.ExperimentalPathApi::class)
class LibraryDetailsGraphTest {
    private lateinit var root: Path
    private lateinit var paths: DesktopPaths
    private var koin: Koin? = null
    private val series = SeriesRef("alpha", "m1")

    @BeforeTest
    fun start() {
        TestMain.set()
        root = Files.createTempDirectory("boundless-details")
        paths = DesktopPaths(root.resolve("Boundless"))
        koin = startDesktopGraph(paths, desktopReportHeader())
    }

    @AfterTest
    fun stop() {
        koin?.close()
        TestMain.reset()
        repeat(TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < TRIES - 1) Thread.sleep(WAIT_MILLIS)
        }
        root.deleteRecursively()
    }

    private fun graph(): Koin = checkNotNull(koin)

    @Test
    fun `a star made on a series page is a title of the Bookmarked filter`() =
        runBlocking {
            val stars = graph().get<ChapterBookmarks>()
            val bookmarked = graph().get<BookmarkedTitles>()
            assertTrue(bookmarked.titles().isEmpty())

            stars.setStarred(series, listOf("c1", "c2"), starred = true, now = 10)

            assertEquals(setOf(series), bookmarked.titles())
            assertEquals(setOf("c1", "c2"), stars.stars.first().starredIn(series))

            stars.setStarred(series, listOf("c1", "c2"), starred = false, now = 20)
            assertTrue(bookmarked.titles().isEmpty())
        }

    @Test
    fun `a display title and a raised rating are kept for the title`() =
        runBlocking {
            val store = graph().get<TitleOverrideStore>()

            store.setDetails(series, "  My Alpha  ", ContentRating.Mature, now = 5)

            val kept = assertNotNull(store.overrides.first()[series])
            assertEquals("My Alpha", kept.title)
            assertEquals(ContentRating.Mature, kept.rating)

            store.setDetails(series, "", null, now = 6)
            assertEquals(null, store.overrides.first()[series], "both empty removes the override")
        }

    @Test
    fun `a picture made into a cover is adopted into the covers folder and the window can read it`() =
        runBlocking {
            val covers = graph().get<CustomCovers>()
            val surface = Surface.makeRasterN32Premul(60, 90)
            surface.canvas.clear(0xFF884422.toInt())
            val png = checkNotNull(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)).bytes
            val made = assertNotNull(CoverPicture.prepare(png, root.resolve("pick")))

            assertIs<Outcome.Success<Unit>>(covers.adopt(series, made))

            val url = assertNotNull(covers.covers.first()[libraryKey(series)])
            assertTrue(url.startsWith("file://"), url)
            val file = assertNotNull(LocalImageFiles.fileOf(url))
            assertTrue(Files.isRegularFile(file), "the picture is a file in the covers folder")
            assertTrue(file.startsWith(paths.preferencesDirectory), "next to the preferences, where the shared code keeps covers: $file")
            assertTrue(!Files.exists(Path.of(made)), "the prepared file was moved, not copied")
            assertNotNull(LocalImageFiles.read(file))

            covers.reset(series)
            assertEquals(null, covers.covers.first()[libraryKey(series)])
            assertTrue(!Files.exists(file), "the picked file goes with the reset")
        }

    @Test
    fun `the connection the Library starts from is bound`() {
        assertNotNull(graph().getOrNull<DownloadNetwork>())
    }

    private companion object {
        const val TRIES = 5
        const val WAIT_MILLIS = 200L
    }
}
