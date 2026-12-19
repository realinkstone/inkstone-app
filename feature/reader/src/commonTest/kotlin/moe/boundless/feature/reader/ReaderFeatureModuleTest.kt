package moe.boundless.feature.reader

import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.common.commonModule
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.core.preferences.TranslationPreferences
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.MemoryOpenReaderSafety
import moe.boundless.data.library.OpenReaderSafety
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.reader.NovelMarks
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeChapterListPreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeNovelMarks
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReaderPreferences
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeSourceSafetyPreferences
import moe.boundless.data.testing.FakeTranslationPreferences
import moe.boundless.feature.reader.platform.AlwaysOpenGate
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.NoAccountProgress
import moe.boundless.feature.reader.platform.NoAutoDelete
import moe.boundless.feature.reader.platform.NoDownloadedPages
import moe.boundless.feature.reader.platform.NoHandoff
import moe.boundless.feature.reader.platform.NoReadingPresence
import moe.boundless.feature.reader.platform.NoTrackers
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.platform.ReadingGate
import moe.boundless.feature.reader.session.ReaderServices
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The module resolves from a graph that holds the stores and the common bindings, which is what the app roots give it. */
class ReaderFeatureModuleTest {
    private fun graph(extra: Module? = null) =
        koinApplication {
            val history = FakeReadingHistory()
            modules(
                commonModule,
                module {
                    single<InstalledSourceRepository> { FakeInstalledSourceRepository(emptyList()) }
                    single<ContentAccess> { FakeContentAccess(ContentRules()) }
                    single<SourceRuntime> { FakeSourceRuntime() }
                    single<ReadMarks> { FakeReadMarks() }
                    single<ReadingHistory> { history }
                    single<ReadingRecorder> { history }
                    single<IncognitoSession> { FakeIncognitoSession() }
                    single<SourceSafetyPreferences> { FakeSourceSafetyPreferences() }
                    single<OpenReaderSafety> { MemoryOpenReaderSafety() }
                    single<NovelMarks> { FakeNovelMarks() }
                    single<ReaderPreferences> { FakeReaderPreferences() }
                    single<ChapterListPreferences> { FakeChapterListPreferences() }
                    single<TranslationPreferences> { FakeTranslationPreferences() }
                    single<Tracer> { NoTracer }
                },
                readerFeatureModule,
            )
            extra?.let { modules(it) }
        }.koin

    @Test
    fun `the reader resolves for a chapter and each call is a new holder`() {
        val koin = graph()
        val chapter = ChapterRef(SeriesRef("src", "m1"), "c1")

        val first = koin.get<ReaderViewModel> { parametersOf(chapter) }
        val second = koin.get<ReaderViewModel> { parametersOf(chapter) }

        assertNotSame(first, second)
    }

    @Test
    fun `the reading settings resolve for each kind`() {
        val koin = graph()

        val comics = koin.get<ReadingSettingsViewModel> { parametersOf(ReadingSettingsKind.Comics) }
        val novels = koin.get<ReadingSettingsViewModel> { parametersOf(ReadingSettingsKind.Novels) }

        assertNotSame(comics, novels)
    }

    @Test
    fun `the reading settings resolve as the page of more unless the sheet is asked for`() {
        val koin = graph()

        val page = koin.get<ReadingSettingsViewModel> { parametersOf(ReadingSettingsKind.Comics) }

        assertSame(ReadingSettingsSurface.Page, page.state.value.surface)
    }

    @Test
    fun `the reading settings resolve as the sheet of the title it was opened from`() {
        val koin = graph()
        val surface = ReadingSettingsSurface.QuickSheet(SeriesRef("src", "m1"))

        val sheet = koin.get<ReadingSettingsViewModel> { parametersOf(ReadingSettingsKind.Comics, surface) }

        assertEquals(surface, sheet.state.value.surface)
    }

    @Test
    fun `the other slices' seams are quiet until a slice binds one`() {
        val seams = graph().get<ReaderServices>().seams

        assertSame(NoReadingPresence, seams.presence)
        assertSame(NoHandoff, seams.handoff)
        assertSame(NoAccountProgress, seams.account)
        assertSame(NoTrackers, seams.trackers)
        assertSame(NoAutoDelete, seams.autoDelete)
        assertSame(AlwaysOpenGate, seams.gate)
        assertSame(NoDownloadedPages, seams.downloads)
    }

    @Test
    fun `a seam bound after the feature module replaces its default`() {
        val gate =
            object : ReadingGate {
                override val open = MutableStateFlow(true)
            }
        val seams = graph(module { single<ReadingGate> { gate } }).get<ReaderServices>().seams

        assertSame(gate, seams.gate)
        assertSame(NoHandoff, seams.handoff)
    }

    @Test
    fun `the platform seams default to the quiet ones until an app root replaces them`() {
        val koin = graph()

        assertSame(NoPageWarmer, koin.get<PageWarmer>())
        assertSame(UnknownNetwork, koin.get<NetworkClassSource>())
        assertTrue(koin.get<ReaderDevice>() === StandardDevice)
    }
}
