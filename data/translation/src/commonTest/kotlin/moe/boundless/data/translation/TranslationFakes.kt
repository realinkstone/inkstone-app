package moe.boundless.data.translation

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.RecognizedBlock
import moe.boundless.core.model.translation.RecognizedLine
import moe.boundless.core.model.translation.TextRect
import moe.boundless.core.model.translation.TranslationException
import okio.FileSystem
import okio.Path
import kotlin.random.Random

/** An engine that reads and translates from tables the test sets, and counts what it was asked. */
internal class FakeEngine :
    PageTextRecognizer,
    OfflineTranslator {
    var packs: MutableSet<String> = mutableSetOf("en", "fr", "ja")
    var identified: String? = "fr"
    var pages: MutableMap<OcrScript, RecognitionResult> = mutableMapOf()
    val recognized = ArrayList<OcrScript>()
    val translations = ArrayList<List<String>>()
    var failTranslate: Exception? = null

    /** While set, a recognition waits for it, so a test can hold the queue still. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun identify(text: String): String? = identified

    override suspend fun recognize(
        page: ImageRef,
        script: OcrScript,
    ): RecognitionResult {
        recognized.add(script)
        gate?.await()
        return pages[script] ?: RecognitionResult(1000, 1500, script, emptyList())
    }

    override suspend fun downloadedLanguages(): Set<String> = packs.toSet()

    override suspend fun download(
        code: String,
        wifiOnly: Boolean,
    ) {
        packs.add(code)
    }

    override suspend fun delete(code: String) {
        packs.remove(code)
    }

    override suspend fun translate(
        source: String,
        target: String,
        texts: List<String>,
    ): List<String> {
        failTranslate?.let { throw it }
        translations.add(texts)
        return texts.map { "[$target]$it" }
    }
}

internal fun latinPage(vararg texts: String): RecognitionResult =
    RecognitionResult(
        1000,
        1500,
        OcrScript.Latin,
        texts.mapIndexed { i, text ->
            RecognizedBlock(listOf(RecognizedLine(text, TextRect(100.0, 100.0 + i * 400.0, 500.0, 150.0 + i * 400.0))))
        },
    )

internal fun tempDirectory(): Path =
    FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-translation-${Random.nextLong().toULong().toString(16)}"

internal fun exception(code: String): TranslationException = TranslationException(code, code)
