package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.desktop.reader.ReaderFixtures
import moe.boundless.desktop.reader.WindowsReaderDevice
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.Themed
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChrome
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/**
 * A window with the reader over a made up chapter, for a person to look at and for the frame time to be measured on a real display:
 * 200 pages, every twentieth a very tall one. `--bench` scrolls it by itself and writes how long each frame took to a file.
 * Not part of the app: it lives with the tests and is started by hand.
 */
fun main(args: Array<String>) {
    val bench = "--bench" in args
    val paged = "--paged" in args
    val folder = Files.createTempDirectory("reader-preview")
    val world = ComicWorld(pages = 0)
    val random = Random(7)
    val refs =
        (0 until PAGES).map { number ->
            val tall = number % TALL_EVERY == TALL_EVERY - 1
            val bytes =
                ReaderFixtures.page(
                    width = 900,
                    height = if (tall) TALL_HEIGHT else 1400 + random.nextInt(300),
                    number = number,
                    format = org.jetbrains.skia.EncodedImageFormat.JPEG,
                )
            val file = folder.resolve("page-$number.jpg")
            Files.write(file, bytes)
            ImageRef("file://$file")
        }
    val chapter = ComicChapter("c1", "Chapter 1", 1.0, refs, endsSeries = false, nextLabel = "Chapter 2")
    val mode = if (paged) ComicReadingMode.PagedLtr else ComicReadingMode.LongStrip
    val settings = ComicReaderSettings(readingMode = mode, dualPageSpread = if (paged) DualPageSpread.Landscape else DualPageSpread.Off)
    val stats = File(System.getProperty("java.io.tmpdir"), "reader-bench.txt")
    val initial =
        ChromeFixtures
            .comic(
                mode = mode,
                pages = PAGES,
                settings = settings,
            ).copy(body = ReaderBody.Comic(ComicBook(listOf(chapter), null)))
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Boundless reader preview",
            state = rememberWindowState(size = DpSize(1180.dp, 780.dp)),
        ) {
            var state by remember { mutableStateOf(initial) }
            var fullscreen by remember { mutableStateOf(false) }
            Themed {
                CompositionLocalProvider(LocalKoin provides world.koin, LocalDesktopPaths provides world.paths) {
                    ReaderContent(
                        state = state,
                        device = WindowsReaderDevice,
                        fullscreen = fullscreen,
                        onFullscreen = { fullscreen = !fullscreen },
                        onEvent = { event ->
                            when (event) {
                                ReaderEvent.ToggleChrome -> {
                                    state = state.copy(chrome = ReaderChrome(!state.chrome.visible))
                                }

                                is ReaderEvent.HoverEdge -> {
                                    if (event.inEdge) state = state.copy(chrome = ReaderChrome(true))
                                }

                                is ReaderEvent.ScrubTo -> {
                                    state =
                                        state.copy(
                                            command =
                                                ReaderCommandRequest(
                                                    System.nanoTime(),
                                                    ReaderCommand.ScrollToFraction("c1", event.fraction),
                                                ),
                                        )
                                }

                                is ReaderEvent.CommandHandled -> {
                                    if (state.command?.id == event.id) state = state.copy(command = null)
                                }

                                is ReaderEvent.ComicViewport -> {
                                    state =
                                        state.copy(
                                            progress =
                                                ReaderProgress(
                                                    fraction =
                                                        if (event.cellCount >
                                                            0
                                                        ) {
                                                            event.cell.toDouble() / event.cellCount
                                                        } else if (event.extent >
                                                            0
                                                        ) {
                                                            event.offset / event.extent
                                                        } else {
                                                            1.0
                                                        },
                                                    page = event.page,
                                                    pageCount = PAGES,
                                                    cellCount = event.cellCount,
                                                ),
                                        )
                                }

                                ReaderEvent.ToggleAutoScroll -> {
                                    state =
                                        state.copy(autoScroll = ReaderAutoScroll(!state.autoScroll.playing, 120.0))
                                }

                                else -> {
                                    // The other events change nothing in the preview.
                                }
                            }
                        },
                    )
                }
            }
            if (bench) {
                LaunchedEffect(Unit) {
                    delay(4_000)
                    state = state.copy(chrome = ReaderChrome(false), autoScroll = ReaderAutoScroll(true, 600.0))
                    delay(1_000)
                    val frames = ArrayList<Long>()
                    var last = 0L
                    val end = System.nanoTime() + BENCH_SECONDS * 1_000_000_000L
                    while (System.nanoTime() < end) {
                        withFrameNanos { now ->
                            if (last != 0L) frames += now - last
                            last = now
                        }
                    }
                    val sorted = frames.sorted()

                    fun ms(index: Int) = sorted[index.coerceIn(0, sorted.lastIndex)] / 1_000_000.0
                    val median = ms(sorted.size / 2)
                    val slow = frames.count { it > sorted[sorted.size / 2] * 3 / 2 }
                    stats.writeText(
                        "frames=${frames.size} median=%.2fms mean=%.2fms p95=%.2fms p99=%.2fms max=%.2fms slowFrames(>1.5x median)=%d refresh~%.0fHz\n"
                            .format(
                                median,
                                frames.average() / 1_000_000.0,
                                ms(sorted.size * 95 / 100),
                                ms(sorted.size * 99 / 100),
                                ms(sorted.lastIndex),
                                slow,
                                1000.0 / median,
                            ),
                    )
                    exitApplication()
                }
            }
        }
    }
}

private const val PAGES = 200
private const val TALL_EVERY = 20
private const val TALL_HEIGHT = 12_000
private const val BENCH_SECONDS = 20L
