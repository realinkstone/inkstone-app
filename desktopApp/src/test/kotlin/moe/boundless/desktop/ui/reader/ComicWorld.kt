package moe.boundless.desktop.ui.reader

import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.reader.ReaderFixtures
import moe.boundless.desktop.reader.ReaderPageFiles
import moe.boundless.desktop.reader.WindowsReaderDevice
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/** A comic on disk and the graph that reads it: what the comic body asks of the app, with no network and no source. */
@OptIn(ExperimentalPathApi::class)
internal class ComicWorld(
    pages: Int = 6,
    width: Int = 800,
    height: Int = 1200,
) : AutoCloseable {
    private val folder: Path = Files.createTempDirectory("comic-world")
    val files =
        ReaderPageFiles(
            PlainImageRequestResolver,
            object : ImageDescrambleGateway {
                override suspend fun descramble(
                    bytes: ByteArray,
                    headers: Map<String, String>,
                    recipe: String?,
                ): Outcome<ByteArray> = Outcome.Success(bytes)
            },
            folder.resolve("cache"),
        )
    val koin: Koin =
        koinApplication {
            modules(
                module {
                    single { files }
                    single<ReaderDevice> { WindowsReaderDevice }
                },
            )
        }.koin

    /** What the body told the holder, in order. */
    val events = CopyOnWriteArrayList<ReaderEvent>()

    val refs: List<ImageRef> = ReaderFixtures.files(folder, pages, width, height).map { ImageRef(it) }

    /** The folders of an install that lives in the temporary folder. */
    val paths = DesktopPaths(folder.resolve("Boundless"))

    fun chapter(
        id: String = "c1",
        endsSeries: Boolean = false,
        next: String? = "Chapter 2",
    ) = ComicChapter(id, "Chapter ${id.removePrefix("c")}", 1.0, refs, endsSeries, next)

    fun book(
        landing: ReaderLanding? = null,
        endsSeries: Boolean = false,
    ) = ComicBook(listOf(chapter(endsSeries = endsSeries)), landing)

    fun strip(): ComicReaderSettings = ComicReaderSettings(readingMode = ComicReadingMode.LongStrip)

    fun paged(
        mode: ComicReadingMode = ComicReadingMode.PagedLtr,
        spread: DualPageSpread = DualPageSpread.Off,
    ): ComicReaderSettings = ComicReaderSettings(readingMode = mode, dualPageSpread = spread)

    inline fun <reified E : ReaderEvent> all(): List<E> = events.filterIsInstance<E>()

    override fun close() {
        files.close()
        koin.close()
        folder.deleteRecursively()
    }
}
