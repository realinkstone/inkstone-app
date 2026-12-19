package moe.boundless.kmp.translation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.RecognizedBlock
import moe.boundless.core.model.translation.RecognizedLine
import moe.boundless.core.model.translation.TextRect
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.data.translation.OfflineTranslator
import moe.boundless.data.translation.PageTextRecognizer
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.max
import kotlin.math.min

/**
 * Live Translation's on-device text recognition and translation (the Flutter `TranslationChannel.kt`): ML Kit reads the text of a page
 * and translates it with language packs the reader downloads. Everything runs on the phone; the only network use is downloading a pack.
 * One page is read at a time, because the recognizer is heavy and a phone has few cores to spare; pack downloads and translation never
 * wait behind a page.
 */
internal class MlKitTranslation(
    private val context: Context,
    private val files: PageFiles,
) : PageTextRecognizer,
    OfflineTranslator {
    private val reading = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val working = Executors.newCachedThreadPool().asCoroutineDispatcher()
    private val recognizers = HashMap<OcrScript, TextRecognizer>()

    override suspend fun recognize(
        page: ImageRef,
        script: OcrScript,
    ): RecognitionResult =
        guarded {
            files.with(page) { path -> withContext(reading) { recognizeFile(path, script) } }
        }

    override suspend fun identify(text: String): String? =
        guarded {
            withContext(working) {
                if (text.isBlank()) return@withContext null
                val client = LanguageIdentification.getClient()
                try {
                    Tasks.await(client.identifyLanguage(text), IDENTIFY_SECONDS, TimeUnit.SECONDS).takeIf { it != "und" }
                } finally {
                    client.close()
                }
            }
        }

    override suspend fun downloadedLanguages(): Set<String> =
        guarded {
            withContext(working) {
                val models =
                    Tasks.await(
                        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java),
                        TASK_SECONDS,
                        TimeUnit.SECONDS,
                    )
                models.map { it.language }.toSet() + ENGLISH
            }
        }

    override suspend fun download(
        code: String,
        wifiOnly: Boolean,
    ) {
        guarded { withContext(working) { downloadBlocking(code, wifiOnly) } }
    }

    override suspend fun delete(code: String) {
        guarded {
            withContext(working) {
                val language = TranslateLanguage.fromLanguageTag(code) ?: return@withContext
                Tasks.await(
                    RemoteModelManager.getInstance().deleteDownloadedModel(TranslateRemoteModel.Builder(language).build()),
                    TASK_SECONDS,
                    TimeUnit.SECONDS,
                )
            }
        }
    }

    override suspend fun translate(
        source: String,
        target: String,
        texts: List<String>,
    ): List<String> =
        guarded {
            withContext(working) {
                val from =
                    TranslateLanguage.fromLanguageTag(source) ?: throw TranslationException("failed", "No translation pack for $source.")
                val to =
                    TranslateLanguage.fromLanguageTag(target) ?: throw TranslationException("failed", "No translation pack for $target.")
                val translator =
                    Translation.getClient(
                        TranslatorOptions
                            .Builder()
                            .setSourceLanguage(from)
                            .setTargetLanguage(to)
                            .build(),
                    )
                try {
                    // The packs are already on the device (the service checked), so this returns at once.
                    Tasks.await(translator.downloadModelIfNeeded(DownloadConditions.Builder().build()), TRANSLATE_SECONDS, TimeUnit.SECONDS)
                    texts.map { Tasks.await(translator.translate(it), TRANSLATE_SECONDS, TimeUnit.SECONDS) }
                } finally {
                    translator.close()
                }
            }
        }

    // A failure the reader can act on keeps its code; anything else gets a fixed message and the raw text rides along for the error log.
    private suspend fun <T> guarded(block: suspend () -> T): T =
        try {
            block()
        } catch (e: TranslationException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw TranslationException("failed", "Not enough memory to read this page.", detail = e.toString())
        } catch (e: IOException) {
            throw TranslationException("failed", "Translation failed.", detail = e.toString())
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw TranslationException("failed", "Translation failed.", detail = e.toString())
        }

    private fun recognizerFor(script: OcrScript): TextRecognizer =
        synchronized(recognizers) {
            recognizers.getOrPut(script) {
                when (script) {
                    OcrScript.Japanese -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
                    OcrScript.Korean -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                    OcrScript.Chinese -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                    OcrScript.Latin -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                }
            }
        }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "NestedBlockDepth")
    private fun recognizeFile(
        path: String,
        script: OcrScript,
    ): RecognitionResult {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) throw TranslationException("failed", "Could not read this page image.")
        val recognizer = recognizerFor(script)
        val sample = if (width > MAX_WIDTH) 2 else 1
        val windowHeight = WINDOW_HEIGHT * sample
        val overlap = WINDOW_OVERLAP * sample
        val blocks = ArrayList<RecognizedBlock>()

        val decoder =
            try {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(path, false)
            } catch (e: IOException) {
                null
            }
        // A format the region decoder cannot open decodes once, whole, and the windows are cut from it.
        val whole = if (decoder == null) decodeWhole(path, sample) else null
        try {
            var top = 0
            var index = 0
            while (top < height) {
                val bottom = min(height, top + windowHeight)
                val last = bottom >= height
                val bitmap =
                    decodeWindow(decoder, whole, top, bottom, width, sample)
                        ?: throw TranslationException("failed", "Could not read this page image.")
                try {
                    val keepTop = if (index == 0) 0 else top + overlap / 2
                    val keepBottom = if (last) height else bottom - overlap / 2
                    val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                    for (block in text.textBlocks) {
                        val lines = ArrayList<RecognizedLine>()
                        var union: Rect? = null
                        var letterSize = 0
                        for (line in block.lines) {
                            val box = line.boundingBox ?: continue
                            // A line cut by the window's own edge is whole in the neighbouring window.
                            if (index > 0 && box.top <= 1) continue
                            if (!last && box.bottom >= bitmap.height - 1) continue
                            val centerY = top + (box.centerY() * sample)
                            if (centerY < keepTop || centerY >= keepBottom) continue
                            lines.add(
                                RecognizedLine(
                                    text = line.text,
                                    rect =
                                        TextRect(
                                            (box.left * sample).toDouble(),
                                            (top + box.top * sample).toDouble(),
                                            (box.right * sample).toDouble(),
                                            (
                                                top +
                                                    box.bottom * sample
                                            ).toDouble(),
                                        ),
                                    confidence = line.confidence.toDouble(),
                                ),
                            )
                            val lineRect = Rect(box)
                            union = union?.also { it.union(lineRect) } ?: lineRect
                            // A line's letter size: its height, or its width for a column.
                            letterSize += if (box.height() > box.width() * COLUMN_RATIO) box.width() else box.height()
                        }
                        if (lines.isEmpty() || union == null) continue
                        val letter = letterSize / lines.size
                        val sampled = BubbleRooms.sampleBackground(bitmap, union, letter)
                        val room = if (sampled.second) BubbleRooms.findRoom(bitmap, union, sampled.first, letter) else null
                        blocks.add(
                            RecognizedBlock(
                                lines = lines,
                                background = sampled.first,
                                flat = sampled.second,
                                room =
                                    room?.let {
                                        TextRect(
                                            (it.left * sample).toDouble(),
                                            (top + it.top * sample).toDouble(),
                                            (
                                                it.right *
                                                    sample
                                            ).toDouble(),
                                            (top + it.bottom * sample).toDouble(),
                                        )
                                    },
                            ),
                        )
                    }
                } finally {
                    bitmap.recycle()
                }
                if (last) break
                top = bottom - overlap
                index++
            }
        } finally {
            decoder?.recycle()
            whole?.recycle()
        }
        return RecognitionResult(width, height, script, blocks)
    }

    private fun decodeWhole(
        path: String,
        sample: Int,
    ): Bitmap {
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        return BitmapFactory.decodeFile(path, options) ?: throw TranslationException("failed", "Could not read this page image.")
    }

    // The rows [top] to [bottom] (in the page's own pixels) as a bitmap, read at 1 / [sample] size.
    private fun decodeWindow(
        decoder: BitmapRegionDecoder?,
        whole: Bitmap?,
        top: Int,
        bottom: Int,
        width: Int,
        sample: Int,
    ): Bitmap? {
        if (decoder != null) {
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            return decoder.decodeRegion(Rect(0, top, width, bottom), options)
        }
        if (whole == null) return null
        val from = min(top / sample, whole.height - 1)
        val rows = min((bottom - top) / sample, whole.height - from)
        if (rows <= 0) return null
        return Bitmap.createBitmap(whole, 0, from, whole.width, rows)
    }

    private fun downloadBlocking(
        code: String,
        wifiOnly: Boolean,
    ) {
        val language = TranslateLanguage.fromLanguageTag(code) ?: throw TranslationException("failed", "No translation pack for $code.")
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network =
            connectivity.activeNetwork
                ?: throw TranslationException("needs_network", "No internet connection to download the language pack.")
        if (wifiOnly) {
            // ML Kit holds a Wi-Fi only download until a Wi-Fi network is up, so say so now.
            val capabilities = connectivity.getNetworkCapabilities(network)
            val onWifi =
                capabilities != null &&
                    (
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    )
            if (!onWifi) {
                throw TranslationException(
                    "needs_wifi",
                    "Connect to Wi-Fi to download language packs, or allow mobile data in Settings > Live Translation.",
                    languages = listOf(code),
                )
            }
        }
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        val model = TranslateRemoteModel.Builder(language).build()
        val manager = RemoteModelManager.getInstance()
        try {
            Tasks.await(manager.download(model, conditions), DOWNLOAD_TIMEOUT_MINUTES, TimeUnit.MINUTES)
        } catch (e: TimeoutException) {
            // Cancel the paused job so a retry starts clean.
            runCatching { Tasks.await(manager.deleteDownloadedModel(model), TASK_SECONDS, TimeUnit.SECONDS) }
            throw TranslationException("failed", "The download took too long. Try again on a faster connection.")
        }
    }

    private companion object {
        // Pages wider than this are read at half size, which keeps a long webtoon strip's windows small without losing the lettering.
        const val MAX_WIDTH = 1800
        const val WINDOW_HEIGHT = 2600

        // Tall enough that a column of vertical lettering fits whole in the stretch two windows share.
        const val WINDOW_OVERLAP = 480
        const val DOWNLOAD_TIMEOUT_MINUTES = 15L
        const val COLUMN_RATIO = 1.6
        const val IDENTIFY_SECONDS = 20L
        const val TASK_SECONDS = 30L
        const val TRANSLATE_SECONDS = 60L
        const val ENGLISH = "en"
    }
}
