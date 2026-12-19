package moe.boundless.data.translation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.data.testing.FakeTranslationPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PageTranslationServiceTest {
    private val directory = tempDirectory()
    private val engine = FakeEngine()
    private val preferences = FakeTranslationPreferences(TranslationSettings(target = "en"))
    private val ref = ImageRef("https://x/p1.jpg", sourceId = "s")

    @AfterTest
    fun cleanUp() {
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    private fun TestScope.service() =
        PageTranslationService(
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
    fun `a french page is read translated and kept`() =
        runTest {
            engine.pages[OcrScript.Latin] = latinPage("BONJOUR TOUT LE MONDE")
            val service = service()
            val result = service.request(ref, "view")
            assertNotNull(result)
            assertEquals("fr", result.sourceLanguage)
            assertEquals("en", result.targetLanguage)
            assertEquals(listOf("[en]Bonjour tout le monde"), result.translated)
            assertEquals(
                PageStatus.Done,
                service.entries.value
                    .getValue(ref.url)
                    .status,
            )
            assertEquals(result, service.resultFor(ref.url))
        }

    @Test
    fun `the second request is answered from the cache with no reading`() =
        runTest {
            engine.pages[OcrScript.Latin] = latinPage("BONJOUR TOUT LE MONDE")
            val service = service()
            service.request(ref, "view")
            val reads = engine.recognized.size
            val calls = engine.translations.size
            service.forget(ref.url)
            val again = service.request(ref, "view")
            assertNotNull(again)
            assertEquals(reads, engine.recognized.size)
            assertEquals(calls, engine.translations.size)
        }

    @Test
    fun `a page already in the target language is reported`() =
        runTest {
            engine.pages[OcrScript.Latin] = latinPage("Hello everyone here")
            engine.identified = "en"
            val service = service()
            assertNull(service.request(ref, "view"))
            val entry = service.entries.value.getValue(ref.url)
            assertEquals(PageStatus.Failed, entry.status)
            assertEquals("same_language", entry.error?.code)
        }

    @Test
    fun `missing packs are named`() =
        runTest {
            engine.pages[OcrScript.Latin] = latinPage("BONJOUR TOUT LE MONDE")
            engine.packs = mutableSetOf("en")
            val service = service()
            assertNull(service.request(ref, "view"))
            val error =
                service.entries.value
                    .getValue(ref.url)
                    .error!!
            assertEquals("model_missing", error.code)
            assertEquals(listOf("fr"), error.languages)
        }

    @Test
    fun `a page with no text is an empty result that is kept`() =
        runTest {
            val service = service()
            val result = service.request(ref, "view")!!
            assertTrue(result.isEmpty)
            assertEquals(
                PageStatus.Done,
                service.entries.value
                    .getValue(ref.url)
                    .status,
            )
        }

    @Test
    fun `a japanese page is found by trying the scripts`() =
        runTest {
            engine.pages[OcrScript.Japanese] =
                latinPage("こんにちは、元気ですか。今日はいい天気ですね。").copy(script = OcrScript.Japanese)
            val service = service()
            val result = service.request(ref, "view", seriesKey = "s:1")
            assertEquals("ja", result?.sourceLanguage)
            assertTrue(OcrScript.Latin in engine.recognized && OcrScript.Japanese in engine.recognized)
        }

    @Test
    fun `a chosen page language is not guessed`() =
        runTest {
            preferences.update { it.copy(source = "ja") }
            engine.pages[OcrScript.Japanese] = latinPage("こんにちは、元気ですか。").copy(script = OcrScript.Japanese)
            val service = service()
            val result = service.request(ref, "view")
            assertEquals("ja", result?.sourceLanguage)
            assertEquals(listOf(OcrScript.Japanese), engine.recognized.distinct())
        }

    @Test
    fun `a page nobody shows any more leaves the queue`() =
        runTest {
            engine.pages[OcrScript.Latin] = latinPage("BONJOUR TOUT LE MONDE")
            val gate = CompletableDeferred<Unit>()
            engine.gate = gate
            val service = service()
            val first = ImageRef("https://x/a.jpg", sourceId = "s")
            val second = ImageRef("https://x/b.jpg", sourceId = "s")
            var secondDone = false
            var secondResult: PageTranslation? = null
            // Not the background scope: its work does not count when the scheduler decides it is idle.
            launch { service.request(first, "one") }
            launch {
                secondResult = service.request(second, "two")
                secondDone = true
            }
            advanceUntilIdle()
            service.release(second.url, "two")
            advanceUntilIdle()
            assertTrue(secondDone)
            assertNull(secondResult)
            assertNull(service.entries.value[second.url])
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                PageStatus.Done,
                service.entries.value
                    .getValue(first.url)
                    .status,
            )
        }
}
