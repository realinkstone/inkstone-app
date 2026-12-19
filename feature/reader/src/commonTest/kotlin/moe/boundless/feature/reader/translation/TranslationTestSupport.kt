package moe.boundless.feature.reader.translation

import kotlinx.coroutines.CompletableDeferred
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
import moe.boundless.data.translation.TextTranslationService
import moe.boundless.data.translation.TranslationCache
import moe.boundless.data.translation.TranslationPlatform
import moe.boundless.feature.reader.ReaderFixture
import okio.FileSystem
import kotlin.random.Random

internal class Engine :
    PageTextRecognizer,
    OfflineTranslator {
    val downloads = ArrayList<String>()
    var failDownload: TranslationException? = null
    var missing: Set<String> = emptySet()

    /** How many batches the translator was asked for. */
    var translateCalls = 0

    /** While set, a batch waits for it, which keeps a chapter in progress. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun identify(text: String): String? = "fr"

    override suspend fun recognize(
        page: ImageRef,
        script: OcrScript,
    ): RecognitionResult = RecognitionResult(100, 100, script, emptyList())

    override suspend fun downloadedLanguages(): Set<String> = setOf("en", "fr") - missing

    override suspend fun download(
        code: String,
        wifiOnly: Boolean,
    ) {
        failDownload?.let { throw it }
        downloads.add(code)
    }

    override suspend fun delete(code: String) = Unit

    override suspend fun translate(
        source: String,
        target: String,
        texts: List<String>,
    ): List<String> {
        translateCalls++
        gate?.await()
        return texts.map { "[$target]$it" }
    }
}

internal fun ReaderFixture.makeTranslation(
    engine: Engine,
    supported: Boolean = true,
    settings: TranslationSettings = TranslationSettings(target = "en", novelSource = "fr"),
): ReaderTranslation {
    val catalog = TranslationCatalog(apple = false)
    val preferences = FakeTranslationPreferences(settings)
    val device = DeviceLanguage { "en" }
    val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-reader-translation-${Random.nextLong().toULong().toString(16)}"
    val pages =
        PageTranslationService(
            engine,
            engine,
            TranslationCache(FileSystem.SYSTEM, dir),
            preferences,
            catalog,
            device,
            NoErrorLog,
            TestDispatcherProvider(dispatcher),
        )
    val cache = TranslationCache(FileSystem.SYSTEM, dir)
    val text = TextTranslationService(engine, engine, cache, preferences, catalog, device, NoErrorLog, TestDispatcherProvider(dispatcher))
    return ReaderTranslation(
        pages,
        text,
        engine,
        preferences,
        TranslationPlatform(supported, canRemovePacks = true, apple = false),
        catalog,
        device,
    )
}
