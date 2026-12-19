package moe.boundless.feature.reader.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.IdSequence
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.MemoryOpenReaderSafety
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
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.reader.NoPageWarmer
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.StandardDevice
import moe.boundless.feature.reader.UnknownNetwork
import moe.boundless.feature.reader.open.ReaderOpener
import moe.boundless.feature.reader.platform.ReaderSeams
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderHostTest {
    private val state = MutableStateFlow(ReaderUiState())
    private val scope = TestScope()
    private val dispatcher = StandardTestDispatcher(scope.testScheduler)
    private val host =
        ReaderHost(
            chapter = ChapterRef(SeriesRef("s", "m"), "c1"),
            services = services(),
            scope = scope,
            lane = dispatcher,
            clock = FixedClock(1_700_000_000_000L),
            state = state,
            ids = IdSequence(),
        )

    private fun services(): ReaderServices {
        val readMarks = FakeReadMarks()
        val incognito = FakeIncognitoSession()
        val history = FakeReadingHistory(incognito)
        return ReaderServices(
            opener =
                ReaderOpener(
                    FakeInstalledSourceRepository(emptyList()),
                    FakeContentAccess(ContentRules()),
                    FakeSourceRuntime(),
                    readMarks,
                    history,
                ),
            preferences = FakeReaderPreferences(),
            chapterList = FakeChapterListPreferences(),
            readMarks = readMarks,
            history = history,
            recorder = history,
            incognito = incognito,
            openSafety = MemoryOpenReaderSafety(),
            safety = FakeSourceSafetyPreferences(),
            marks = FakeNovelMarks(),
            warmer = NoPageWarmer,
            network = UnknownNetwork,
            device = StandardDevice,
            seams = ReaderSeams(),
            tracer = RecordingTracer(),
            dispatchers = TestDispatcherProvider(dispatcher),
        )
    }

    private class FixedClock(
        private val millis: Long,
    ) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    @Test
    fun `the host reads the wall clock in milliseconds`() {
        assertEquals(1_700_000_000_000L, host.now())
    }

    @Test
    fun `a toast gets its own id each time`() {
        host.toast("one")
        val first = state.value.toast
        host.toast("two")
        val second = state.value.toast
        assertEquals("one", first?.text)
        assertEquals("two", second?.text)
        assertNotEquals(first?.id, second?.id)
    }

    @Test
    fun `a toast carries the symbol it was given and none by default`() {
        host.toast("plain")
        assertNull(state.value.toast?.icon)

        host.toast("Skipped 2 read chapters", ReaderToastIcon.SkippedChapters)
        assertEquals(ReaderToastIcon.SkippedChapters, state.value.toast?.icon)
    }

    @Test
    fun `a command carries its id for the view to hand back`() {
        host.command(ReaderCommand.ResetZoom)
        val request = state.value.command
        assertEquals(ReaderCommand.ResetZoom, request?.command)
        assertTrue((request?.id ?: -1L) >= 0L)
    }

    @Test
    fun `a navigation request names the destination`() {
        host.navigate(ReaderDestination.Close)
        assertEquals(ReaderDestination.Close, state.value.navRequest?.destination)
    }

    @Test
    fun `a message keeps its error flag`() {
        host.message("Could not save", isError = true)
        assertEquals("Could not save", state.value.message?.text)
        assertTrue(state.value.message?.isError == true)
    }

    @Test
    fun `an update changes only what it copies`() {
        host.toast("keep")
        host.update { it.copy(message = null) }
        assertEquals("keep", state.value.toast?.text)
    }

    @Test
    fun `before a holder installs the controls they do not move`() {
        host.chrome.toggle()
        host.chrome.activity()

        assertEquals(ReaderUiState(), state.value)
    }

    @Test
    fun `before a session exists stepping and progress do nothing`() =
        runTest {
            host.steps.step(forward = true, cause = StepCause.Button)
            host.progress.moved("c1", 0.5, null)
            assertEquals(ReaderUiState(), state.value)
        }
}
