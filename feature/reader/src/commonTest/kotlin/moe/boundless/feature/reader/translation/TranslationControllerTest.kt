package moe.boundless.feature.reader.translation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.data.testing.FakeTranslationPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.translation.OfflineTranslator
import moe.boundless.data.translation.PageTextRecognizer
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.data.translation.TranslationCache
import moe.boundless.data.translation.TranslationPlatform
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.runReaderTest
import okio.FileSystem
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TranslationControllerTest {
    private fun ReaderFixture.firstPageUrl(): String = "https://cdn.example.com/p0.jpg"

    @Test
    fun `a comic on a device that can translate offers the feature`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            assertTrue(state.translation.available)
            assertEquals("src:m1", state.translation.seriesKey)
        }

    @Test
    fun `a device that cannot translate offers nothing`() =
        runReaderTest {
            translation = makeTranslation(Engine(), supported = false)
            settle()
            assertFalse(state.translation.available)
        }

    @Test
    fun `a page asked for is wanted and stopping puts the original back`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.TranslatePage("c2", 0))
            settle()
            val url = firstPageUrl()
            assertTrue(state.translation.wants(url) && state.translation.isManual(url))
            send(ReaderEvent.ToggleOriginal("c2", 0))
            settle()
            assertTrue(state.translation.showsOriginal(url))
            send(ReaderEvent.StopTranslatingPage("c2", 0))
            settle()
            assertFalse(state.translation.wants(url))
            assertFalse(state.translation.showsOriginal(url))
        }

    @Test
    fun `the chapter switch wants every page and off clears the originals`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetChapterTranslation(true))
            settle()
            assertTrue(state.translation.wants("https://cdn.example.com/p1.jpg"))
            send(ReaderEvent.ToggleOriginal("c2", 1))
            send(ReaderEvent.SetChapterTranslation(false))
            settle()
            assertFalse(state.translation.chapterOn)
            assertTrue(state.translation.original.isEmpty())
        }

    @Test
    fun `a missing pack is offered once and declining stops the asking`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetChapterTranslation(true))
            send(ReaderEvent.TranslationProblem("u1", "model_missing", "packs", listOf("fr")))
            settle()
            val prompt = state.translation.prompt as TranslationPrompt.Download
            assertEquals(listOf("fr"), prompt.languages)
            assertEquals("chapter", prompt.noun)
            send(ReaderEvent.AnswerPackPrompt(download = false))
            settle()
            assertNull(state.translation.prompt)
            send(ReaderEvent.TranslationProblem("u2", "model_missing", "packs", listOf("fr")))
            settle()
            assertNull(state.translation.prompt)
        }

    @Test
    fun `accepting downloads the packs and asks every page again`() =
        runReaderTest {
            val engine = Engine()
            translation = makeTranslation(engine)
            settle()
            send(ReaderEvent.TranslationProblem("u1", "model_missing", "packs", listOf("fr", "ja")))
            settle()
            send(ReaderEvent.AnswerPackPrompt(download = true))
            settle()
            assertEquals(listOf("fr", "ja"), engine.downloads)
            assertNull(state.translation.prompt)
            assertEquals(1, state.translation.retry)
            assertEquals("Language packs ready.", state.toast?.text)
        }

    @Test
    fun `a failed download says why and keeps the retry count`() =
        runReaderTest {
            val engine = Engine().also { it.failDownload = TranslationException("needs_wifi", "Connect to Wi-Fi.") }
            translation = makeTranslation(engine)
            settle()
            send(ReaderEvent.TranslationProblem("u1", "model_missing", "packs", listOf("fr")))
            settle()
            send(ReaderEvent.AnswerPackPrompt(download = true))
            settle()
            assertNull(state.translation.prompt)
            assertEquals(0, state.translation.retry)
            assertEquals("Connect to Wi-Fi.", state.toast?.text)
        }

    @Test
    fun `a chapter run reports each kind of problem once`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetChapterTranslation(true))
            send(ReaderEvent.TranslationProblem("u1", "same_language", "This page is already in English.", emptyList()))
            settle()
            val first = state.toast
            assertNotNull(first)
            send(ReaderEvent.ToastShown(first.id))
            send(ReaderEvent.TranslationProblem("u2", "same_language", "This page is already in English.", emptyList()))
            settle()
            assertNull(state.toast)
        }

    @Test
    fun `a notice for a page asked for by hand is shown`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.TranslatePage("c2", 0))
            send(ReaderEvent.TranslationNotice(firstPageUrl(), "No text found on this page."))
            settle()
            assertEquals("No text found on this page.", state.toast?.text)
        }

    @Test
    fun `the chapter on counts every page as wanted and the pages translated ahead as done`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            assertEquals(TranslationProgress(), state.translation.progress)
            send(ReaderEvent.SetChapterTranslation(true))
            settle()
            val pages = (state.body as moe.boundless.feature.reader.ReaderBody.Comic).book.chapters.sumOf { it.pages.size }
            assertEquals(pages, state.translation.progress.total)
            // The two pages after the one on screen are translated ahead; the rest wait for the reader.
            assertTrue(state.translation.progress.done in 1 until pages)
            assertTrue(state.translation.progress.fraction > 0.0 && state.translation.progress.fraction < 1.0)
            assertFalse(state.translation.progress.finished)
            send(ReaderEvent.SetChapterTranslation(false))
            settle()
            assertEquals(0, state.translation.progress.total)
        }

    @Test
    fun `a page asked for by hand is the whole of the progress`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.TranslatePage("c2", 0))
            settle()
            assertEquals(1, state.translation.progress.total)
            send(ReaderEvent.StopTranslatingPage("c2", 0))
            settle()
            assertEquals(0, state.translation.progress.total)
        }

    @Test
    fun `the reader opens knowing the language pages translate into`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            assertEquals("en", state.translation.target)
            assertEquals("English", state.translation.targetLabel)
        }

    @Test
    fun `the quick menu lists the target first then English and marks the packs on the device`() =
        runReaderTest {
            val engine = Engine()
            translation =
                makeTranslation(
                    engine,
                    settings =
                        moe.boundless.core.model.translation
                            .TranslationSettings(target = "fr"),
                )
            settle()
            send(ReaderEvent.OpenTranslationMenu)
            settle()
            val languages = state.translation.languages
            assertEquals(listOf("fr", "en"), languages.take(2).map { it.code })
            assertTrue(languages.first { it.code == "fr" }.installed)
            assertTrue(languages.first { it.code == "en" }.installed)
            assertFalse(languages.first { it.code == "ja" }.installed)
        }

    @Test
    fun `choosing a language is saved asks every page again and says so`() =
        runReaderTest {
            val setup = makeTranslation(Engine())
            translation = setup
            settle()
            send(ReaderEvent.SetTranslationTarget("fr"))
            settle()
            assertEquals("fr", setup.preferences.current().target)
            assertEquals("fr", state.translation.target)
            assertEquals(1, state.translation.retry)
            assertEquals("Pages will translate into French", state.toast?.text)
        }

    @Test
    fun `choosing the language already in use changes nothing and so does one the translator does not know`() =
        runReaderTest {
            val setup = makeTranslation(Engine())
            translation = setup
            settle()
            send(ReaderEvent.SetTranslationTarget("en"))
            send(ReaderEvent.SetTranslationTarget("xx"))
            settle()
            assertEquals(0, state.translation.retry)
            assertEquals("en", setup.preferences.current().target)
        }

    @Test
    fun `translate now turns the chapter on and asks for every page`() =
        runReaderTest {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.TranslateChapterNow)
            settle()
            assertTrue(state.translation.chapterOn)
            assertTrue(state.translation.progress.total > 0)
        }
}
