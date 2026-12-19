package moe.boundless.data.translation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.data.testing.FakeTranslationPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TextTranslationServiceTest {
    private val directory = tempDirectory()
    private val engine = FakeEngine()
    private val preferences = FakeTranslationPreferences(TranslationSettings(target = "en", novelSource = "fr"))
    private val chapter = listOf("Il était une fois un roi.", "* * *", "Il avait trois fils.")

    @AfterTest
    fun cleanUp() {
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    private fun TestScope.service() =
        TextTranslationService(
            engine,
            engine,
            TranslationCache(FileSystem.SYSTEM, directory),
            preferences,
            TranslationCatalog(apple = false),
            DeviceLanguage { "en" },
            NoErrorLog,
            TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

    @Test
    fun `a chapter is translated paragraph by paragraph`() =
        runTest {
            val job = service().translate(chapter, seriesKey = "s:1")
            val state = job.await()
            assertEquals(ChapterStatus.Ready, state.status)
            assertEquals(listOf("[en]Il était une fois un roi.", "* * *", "[en]Il avait trois fils."), state.result)
            assertEquals(1.0, state.fraction)
        }

    @Test
    fun `a translated chapter opens again without the translator`() =
        runTest {
            val service = service()
            service.translate(chapter, "s:1").await()
            val calls = engine.translations.size
            service.forgetAll()
            val again = service.translate(chapter, "s:1").await()
            assertEquals(ChapterStatus.Ready, again.status)
            assertEquals(calls, engine.translations.size)
        }

    @Test
    fun `a missing pack asks to download it`() =
        runTest {
            engine.packs = mutableSetOf("en")
            val state = service().translate(chapter, "s:1").await()
            assertEquals(ChapterStatus.NeedsPacks, state.status)
            assertEquals(listOf("fr"), state.missingPacks)
        }

    @Test
    fun `text already in the target language is said so`() =
        runTest {
            preferences.update { it.copy(novelSource = "en") }
            assertEquals(ChapterStatus.SameLanguage, service().translate(chapter, "s:1").await().status)
        }

    @Test
    fun `the language is found by voting when it is not set`() =
        runTest {
            preferences.update { it.copy(novelSource = "auto") }
            val state = service().translate(chapter.map { "$it Et puis, il partit au loin sans rien dire à personne." }, "s:1").await()
            assertEquals(ChapterStatus.Ready, state.status)
            assertEquals("fr", state.source)
        }

    @Test
    fun `a language nobody can name is unknown`() =
        runTest {
            preferences.update { it.copy(novelSource = "auto") }
            engine.identified = null
            val state = service().translate(chapter.map { "$it Et puis, il partit au loin sans rien dire à personne." }, "").await()
            assertEquals(ChapterStatus.UnknownLanguage, state.status)
        }

    @Test
    fun `a chapter with nothing to read is ready as it is`() =
        runTest {
            preferences.update { it.copy(novelSource = "auto") }
            val state = service().translate(listOf("***", "---"), "s:1").await()
            assertEquals(ChapterStatus.Ready, state.status)
            assertEquals(listOf("***", "---"), state.result)
        }

    @Test
    fun `a failing translator fails the chapter after one retry`() =
        runTest {
            engine.failTranslate = IllegalStateException("boom")
            val state = service().translate(chapter, "s:1").await()
            assertEquals(ChapterStatus.Failed, state.status)
            assertEquals("Could not translate this chapter.", state.message)
        }

    @Test
    fun `a job cancelled in the queue completes without running`() =
        runTest {
            val service = service()
            val first = service.translate(chapter, "s:1", urgent = true)
            val second = service.translate(listOf("Un autre chapitre commence ici."), "s:2", urgent = false)
            second.cancel()
            advanceUntilIdle()
            assertEquals(ChapterStatus.Ready, first.await().status)
            assertTrue(second.cancelled)
            assertEquals(ChapterStatus.Queued, second.await().status)
        }

    @Test
    fun `lines are translated with blanks kept`() =
        runTest {
            val out = service().translateLines(listOf("Bonjour", "", "Merci beaucoup"))
            assertEquals("fr", out.source)
            assertEquals(listOf("[en]Bonjour", "", "[en]Merci beaucoup"), out.lines)
        }

    @Test
    fun `lines in the target language are refused`() =
        runTest {
            val error = assertFailsWith<TranslationException> { service().translateLines(listOf("Hello"), source = "en") }
            assertEquals("same_language", error.code)
        }

    @Test
    fun `too much selected text is refused`() =
        runTest {
            val error = assertFailsWith<TranslationException> { service().translateLines(listOf("a".repeat(4001))) }
            assertEquals("failed", error.code)
        }
}
