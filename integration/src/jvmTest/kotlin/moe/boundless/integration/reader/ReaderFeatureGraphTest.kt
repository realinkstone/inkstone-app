package moe.boundless.integration.reader

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.reader.NovelMarks
import moe.boundless.data.reader.readerDataModule
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.integration.flowTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * The Koin graph of the reader over the real data layer, in the pattern of `FeatureGraphTest`: every state holder and store the
 * reader needs resolves out of the modules an app lists, with the production database, preferences, library contracts and source
 * runtime behind it. A missing binding or a parameter in the wrong position fails here and not at the first chapter on a device.
 */
class ReaderFeatureGraphTest {
    private val chapter = ChapterRef(SeriesRef("ext", "m1"), "c1")

    @Test
    fun `the reader resolves with a chapter as its one parameter`() =
        readerTest { graph ->
            graph.reader(chapter)
            graph.reader(ChapterRef(SeriesRef("ext", "m2"), "c9"))
        }

    @Test
    fun `a reader gets a new state holder each time it opens`() =
        readerTest { graph ->
            assertNotSame(graph.reader(chapter).viewModel, graph.reader(chapter).viewModel)
        }

    @Test
    fun `the Reading settings resolve for both kinds as the page and as the quick sheet`() =
        readerTest { graph ->
            for (kind in ReadingSettingsKind.entries) {
                graph.settingsPage(kind)
                graph.quickSheet(kind, chapter.series)
            }
        }

    @Test
    fun `the reader stores resolve out of the real graph and are one instance for the whole app`() =
        readerTest { graph ->
            assertSame(graph.preferences, graph.base.koin.get<ReaderPreferences>())
            assertSame(graph.marks, graph.base.koin.get<NovelMarks>())
            assertSame(graph.chapterList, graph.base.koin.get<ChapterListPreferences>())
            assertEquals(ReaderSettings(), graph.preferences.settings.first())
        }

    @Test
    fun `the reader writes through the stores the other screens read`() =
        readerTest { graph ->
            assertSame(graph.base.readMarks, graph.base.koin.get<ReadMarks>())
            assertSame<Any>(graph.base.history, graph.base.koin.get<ReadingRecorder>())
            assertSame(graph.base.history, graph.base.koin.get<ReadingHistory>())
            assertSame(graph.base.incognito, graph.base.koin.get<IncognitoSession>())
        }

    @Test
    fun `the three platform seams have quiet defaults until an app binds its own`() =
        flowTest { base ->
            base.koin.loadModules(listOf(readerPreferencesModule, readerDataModule, readerFeatureModule))

            val warm = base.koin.get<PageWarmer>().warm(ImageRef("https://cdn.example/1.jpg"), 1080)
            val network = base.koin.get<NetworkClassSource>()
            val device = base.koin.get<ReaderDevice>()

            assertIs<Outcome.Success<Unit>>(warm)
            assertEquals(NetworkClass.Other, network.current)
            assertEquals(NetworkClass.Other, network.refresh())
            assertEquals(PerformanceTier.Standard, device.tier)
            assertFalse(device.supportsVolumeKeys)
        }

    @Test
    fun `a seam an app binds replaces the default and the reader asks the app's one`() =
        readerTest { graph ->
            assertSame(graph.warmer, graph.base.koin.get<PageWarmer>())
        }
}
