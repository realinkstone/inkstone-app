package moe.boundless.data.translation

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.Bubble
import moe.boundless.core.model.translation.ChapterTranslation
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.RecognizedBlock
import moe.boundless.core.model.translation.RecognizedLine
import moe.boundless.core.model.translation.TextRect
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/** What a series was last read as: the script, and for the Latin alphabet the language the page was identified as. */
public data class SeriesHint(
    val script: OcrScript,
    val language: String?,
)

/**
 * What reading and translating pages has produced, kept on disk so a page opens already translated the second time (the Flutter
 * `TranslationCache`). Two tiers: the recognized bubbles of a page (one per page, whatever the language) and each target language's
 * translation of them. A page is identified by its address, so a different file at the same address is read again only after the
 * pipeline version changes. Files are small JSON; the oldest written go first once the pages pass [maxBytes]. Translated chapters are a
 * second family in the same folder with their own budget, [maxTextBytes], since one chapter is far bigger than one page.
 */
public class TranslationCache(
    private val fileSystem: FileSystem,
    private val directory: Path,
    private val maxBytes: Long = DEFAULT_PAGE_BYTES,
    private val maxTextBytes: Long = DEFAULT_TEXT_BYTES,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val hintLock = Mutex()
    private var writesSincePrune = 0

    /** The bubbles recognized on the page, or null. */
    public suspend fun readRecognition(
        key: String,
        script: OcrScript?,
    ): RecognitionResult? = read("$key-ocr-${script?.wire ?: "any"}") { json.decodeFromString<RecognitionDto>(it).toModel() }

    /** Keeps what reading a page found. */
    public suspend fun writeRecognition(
        key: String,
        result: RecognitionResult,
    ) {
        write("$key-ocr-${result.script.wire}", json.encodeToString(RecognitionDto.serializer(), RecognitionDto.of(result)))
    }

    /** The translation of a page into [target], read as [source] (the Page Language setting: `auto` or a code), so a page read as one language is not served for another. */
    public suspend fun readTranslation(
        key: String,
        target: String,
        source: String,
    ): PageTranslation? = read("$key-tr-$target-$source") { json.decodeFromString<PageDto>(it).toModel() }

    /** Keeps the translation of a page. */
    public suspend fun writeTranslation(
        key: String,
        translation: PageTranslation,
        source: String,
    ) {
        write("$key-tr-${translation.targetLanguage}-$source", json.encodeToString(PageDto.serializer(), PageDto.of(translation)))
    }

    /** The translation of a chapter into [target], made with the Novel Language setting at [sourcePref]. It may be partial: see [ChapterTranslation.isComplete]. */
    public suspend fun readChapter(
        key: String,
        target: String,
        sourcePref: String,
    ): ChapterTranslation? = read("text-$key-$target-$sourcePref") { json.decodeFromString<ChapterDto>(it).toModel() }

    /** Keeps the translation of a chapter, whole or partial. */
    public suspend fun writeChapter(
        key: String,
        translation: ChapterTranslation,
        sourcePref: String,
    ) {
        write(
            "text-$key-${translation.targetLanguage}-$sourcePref",
            json.encodeToString(ChapterDto.serializer(), ChapterDto.of(translation)),
        )
    }

    /** What the series [seriesKey] was last read as, or null. */
    public suspend fun readHint(seriesKey: String): SeriesHint? {
        val raw = readHints()[seriesKey] ?: return null
        val parts = raw.split('|')
        val script = OcrScript.fromWire(parts.first()) ?: return null
        return SeriesHint(script, parts.getOrNull(1)?.takeIf { it.isNotEmpty() })
    }

    /** Remembers what the series [seriesKey] is written in, so only its first page races the scripts. */
    public suspend fun writeHint(
        seriesKey: String,
        script: OcrScript,
        language: String? = null,
    ) {
        putHint(seriesKey, if (language == null) script.wire else "${script.wire}|$language")
    }

    /** The language a novel series was last found to be written in, as a translator code, or null. */
    public suspend fun readLanguageHint(seriesKey: String): String? = readHints()["novel:$seriesKey"]?.takeIf { it.isNotEmpty() }

    /** Remembers the language of a novel series. */
    public suspend fun writeLanguageHint(
        seriesKey: String,
        language: String,
    ) {
        putHint("novel:$seriesKey", language)
    }

    /** Bytes the cache holds. */
    public suspend fun sizeBytes(): Long = runCatching { files().sumOf { fileSystem.metadata(it).size ?: 0L } }.getOrDefault(0L)

    /** Deletes everything the cache holds. */
    public suspend fun clear() {
        runCatching { files().forEach { fileSystem.delete(it) } }
    }

    /** Deletes the oldest written files of each family until the family fits its budget: pages [maxBytes], chapters [maxTextBytes]. */
    public suspend fun prune() {
        runCatching {
            val pages = ArrayList<Path>()
            val texts = ArrayList<Path>()
            for (file in files()) {
                if (file.name == HINTS_FILE) continue
                (if (file.name.startsWith("text-")) texts else pages).add(file)
            }
            trim(pages, maxBytes)
            trim(texts, maxTextBytes)
        }
    }

    private fun files(): List<Path> =
        if (fileSystem.exists(directory)) {
            fileSystem.list(directory).filter {
                fileSystem.metadataOrNull(it)?.isRegularFile == true
            }
        } else {
            emptyList()
        }

    private fun trim(
        files: List<Path>,
        budget: Long,
    ) {
        val sized = files.map { it to fileSystem.metadata(it) }
        var total = sized.sumOf { it.second.size ?: 0L }
        if (total <= budget) return
        for ((file, meta) in sized.sortedBy { it.second.lastModifiedAtMillis ?: 0L }) {
            if (total <= budget * PRUNE_TARGET) break
            fileSystem.delete(file)
            total -= meta.size ?: 0L
        }
    }

    private fun <T : Any> read(
        name: String,
        decode: (String) -> T,
    ): T? =
        runCatching {
            val file = directory / "$name.json"
            if (!fileSystem.exists(file)) null else decode(fileSystem.source(file).buffer().use { it.readUtf8() })
        }.getOrNull()

    private suspend fun write(
        name: String,
        text: String,
    ) {
        runCatching {
            fileSystem.createDirectories(directory)
            val file = directory / "$name.json"
            val part = directory / "$name.json.part"
            fileSystem.sink(part).buffer().use { it.writeUtf8(text) }
            fileSystem.atomicMove(part, file)
            if (++writesSincePrune >= PRUNE_EVERY) {
                writesSincePrune = 0
                prune()
            }
        }
        // A failed write only costs a repeat of the work.
    }

    private fun readHints(): Map<String, String> = read(HINTS_NAME) { json.decodeFromString<Map<String, String>>(it) } ?: emptyMap()

    private suspend fun putHint(
        key: String,
        value: String,
    ) {
        hintLock.withLock {
            val hints = LinkedHashMap(readHints())
            hints.remove(key)
            hints[key] = value
            while (hints.size > MAX_HINTS) hints.remove(hints.keys.first())
            write(
                HINTS_NAME,
                json.encodeToString(
                    kotlinx.serialization.builtins.MapSerializer(
                        kotlinx.serialization.serializer<String>(),
                        kotlinx.serialization.serializer<String>(),
                    ),
                    hints,
                ),
            )
        }
    }

    /** The identity of pages and chapters. */
    public companion object {
        /** Bump to throw away every cached result after the pipeline changes. */
        public const val PIPELINE_VERSION: Int = 4

        /** The same for translated chapters, kept apart so bumping the page version never throws away novels. */
        public const val TEXT_PIPELINE_VERSION: Int = 1

        private const val DEFAULT_PAGE_BYTES = 24L * 1024 * 1024
        private const val DEFAULT_TEXT_BYTES = 32L * 1024 * 1024
        private const val HINTS_NAME = "hints"
        private const val HINTS_FILE = "hints.json"
        private const val MAX_HINTS = 300
        private const val PRUNE_EVERY = 20
        private const val PRUNE_TARGET = 0.8
        private const val PAGE_KEY_CHARS = 24
        private const val TEXT_KEY_CHARS = 32
        private const val HASH_CHARS = 12

        /** The identity of the page at [ref]: it changes with the address and the source. */
        public fun pageKey(ref: ImageRef): String = sha1("$PIPELINE_VERSION|${ref.sourceId.orEmpty()}|${ref.url}").take(PAGE_KEY_CHARS)

        /** The identity of a chapter: it changes when any paragraph does, and when the text pipeline version does. */
        public fun textKey(paragraphs: List<String>): String =
            sha1("$TEXT_PIPELINE_VERSION|${paragraphs.joinToString("\u0001")}").take(TEXT_KEY_CHARS)

        /** A short fingerprint of one paragraph, kept in a chapter's entry so a stale entry is told apart from the chapter it was made for. */
        public fun paragraphHash(paragraph: String): String = sha1(paragraph).take(HASH_CHARS)

        private fun sha1(text: String): String = text.encodeUtf8().sha1().hex()
    }
}

@Serializable
private class LineDto(
    val t: String = "",
    val l: Double,
    val tp: Double,
    val r: Double,
    val b: Double,
    val c: Double = 1.0,
)

@Serializable
private class BlockDto(
    val lines: List<LineDto> = emptyList(),
    val bg: Int? = null,
    val flat: Boolean = true,
    val room: List<Double>? = null,
)

@Serializable
private class RecognitionDto(
    val w: Int,
    val h: Int,
    val script: String,
    val blocks: List<BlockDto> = emptyList(),
) {
    fun toModel(): RecognitionResult =
        RecognitionResult(
            width = w,
            height = h,
            script = OcrScript.fromWire(script) ?: OcrScript.Latin,
            blocks =
                blocks.map { block ->
                    RecognizedBlock(
                        lines = block.lines.map { RecognizedLine(it.t, TextRect(it.l, it.tp, it.r, it.b), it.c) },
                        background = block.bg,
                        flat = block.flat,
                        room = rectOf(block.room),
                    )
                },
        )

    companion object {
        fun of(result: RecognitionResult): RecognitionDto =
            RecognitionDto(
                w = result.width,
                h = result.height,
                script = result.script.wire,
                blocks =
                    result.blocks.map { block ->
                        BlockDto(
                            lines =
                                block.lines.map {
                                    LineDto(
                                        it.text,
                                        it.rect.left,
                                        it.rect.top,
                                        it.rect.right,
                                        it.rect.bottom,
                                        it.confidence,
                                    )
                                },
                            bg = block.background,
                            flat = block.flat,
                            room = block.room?.let(::listOf4),
                        )
                    },
            )
    }
}

@Serializable
private class BubbleDto(
    val text: String = "",
    val l: Double,
    val tp: Double,
    val r: Double,
    val b: Double,
    val g: Double,
    val v: Boolean = false,
    val bg: Int? = null,
    val flat: Boolean = true,
    val room: List<Double>? = null,
)

@Serializable
private class PageDto(
    val src: String = "",
    val dst: String = "",
    val aspect: Double = 1.0,
    val pw: Int = 0,
    val ph: Int = 0,
    val bubbles: List<BubbleDto> = emptyList(),
    val tr: List<String> = emptyList(),
) {
    fun toModel(): PageTranslation =
        PageTranslation(
            sourceLanguage = src,
            targetLanguage = dst,
            pageAspect = aspect,
            bubbles = bubbles.map { Bubble(it.text, TextRect(it.l, it.tp, it.r, it.b), it.g, it.v, it.bg, it.flat, rectOf(it.room)) },
            translated = tr,
            pageWidth = pw,
            pageHeight = ph,
        )

    companion object {
        fun of(page: PageTranslation): PageDto =
            PageDto(
                src = page.sourceLanguage,
                dst = page.targetLanguage,
                aspect = page.pageAspect,
                pw = page.pageWidth,
                ph = page.pageHeight,
                bubbles =
                    page.bubbles.map {
                        BubbleDto(
                            it.text,
                            it.rect.left,
                            it.rect.top,
                            it.rect.right,
                            it.rect.bottom,
                            it.glyphSize,
                            it.vertical,
                            it.background,
                            it.flat,
                            it.room?.let(::listOf4),
                        )
                    },
                tr = page.translated,
            )
    }
}

@Serializable
private class ChapterDto(
    val src: String = "",
    val dst: String = "",
    @SerialName("h") val hashes: List<String> = emptyList(),
    @SerialName("u") val units: List<String?> = emptyList(),
) {
    fun toModel(): ChapterTranslation = ChapterTranslation(src, dst, hashes, units)

    companion object {
        fun of(chapter: ChapterTranslation): ChapterDto =
            ChapterDto(chapter.sourceLanguage, chapter.targetLanguage, chapter.paragraphHashes, chapter.units)
    }
}

private fun listOf4(rect: TextRect): List<Double> = listOf(rect.left, rect.top, rect.right, rect.bottom)

private fun rectOf(values: List<Double>?): TextRect? =
    if (values == null ||
        values.size < 4
    ) {
        null
    } else {
        TextRect(values[0], values[1], values[2], values[3])
    }
