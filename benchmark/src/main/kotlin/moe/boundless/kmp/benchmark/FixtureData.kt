package moe.boundless.kmp.benchmark

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.min
import kotlin.random.Random

/** The size class of a generated comic page. The shapes are what the reader's budgets are written against (ADR 0016). */
internal enum class PageShape(
    val width: Int,
    val height: Int,
) {
    /** An ordinary page. */
    Normal(900, 1_300),

    /** A webtoon strip page that decodes to 55 MB whole, so the reader has to tile it. */
    Strip(900, 16_000),

    /** A two page spread. */
    Wide(2_400, 1_200),
}

/**
 * Everything the reader benchmarks serve, generated from one seed so every run reads the same pages and the same text. The
 * comic's pages are drawn once per process with [Canvas] and kept as JPEG bytes; all three chapters serve the same 200 pictures
 * under their own addresses, so a chapter is a different download of the same page set. Nothing here ships.
 */
internal object FixtureData {
    /** The repository's source id, the folder its code is served from. */
    const val SOURCE_ID = "fixture"

    /** The source's name. The journeys pick the source by this text. */
    const val SOURCE_NAME = "Fixture"
    const val COMIC_ID = "comic"
    const val NOVEL_ID = "novel"
    const val COMIC_TITLE = "Fixture Comic"
    const val NOVEL_TITLE = "Fixture Novel"

    /** The novel's long chapter (200,000 characters) and its short one, by the names the series page shows. */
    const val NOVEL_CHAPTER_ONE = "Part One"
    const val NOVEL_CHAPTER_TWO = "Part Two"

    /** The comic's chapter ids and the pages in each. */
    val comicChapterIds: List<String> = listOf("c1", "c2", "c3")
    const val PAGES_PER_CHAPTER = 200

    /** The novel's chapter ids, long one first. */
    val novelChapterIds: List<String> = listOf("n1", "n2")

    /** The length of the novel's first chapter, about 700 paragraphs. */
    const val NOVEL_LONG_CHARACTERS = 200_000
    private const val NOVEL_SHORT_CHARACTERS = 3_000

    private const val SEED = 20_261_017L
    private const val STRIP_EVERY = 40
    private const val STRIP_AT = 19
    private const val WIDE_EVERY = 33
    private const val WIDE_AT = 7
    private const val PAGE_QUALITY = 80
    private const val COVER_QUALITY = 85
    private const val PANEL_SPACING_PX = 130
    private const val STRIP_MARK_EVERY_PX = 1_000
    private const val PARAGRAPH_MIN = 200
    private const val PARAGRAPH_SPAN = 170
    private const val SENTENCE_MIN_WORDS = 6
    private const val SENTENCE_WORD_SPAN = 9
    private const val LINK_WORD_EVERY = 3

    /** The shape of the page at [pageIndex]: a strip wins over a spread where both would apply. */
    fun shapeOf(pageIndex: Int): PageShape =
        when {
            pageIndex % STRIP_EVERY == STRIP_AT -> PageShape.Strip
            pageIndex % WIDE_EVERY == WIDE_AT -> PageShape.Wide
            else -> PageShape.Normal
        }

    private val pages: List<ByteArray> by lazy { List(PAGES_PER_CHAPTER) { drawPage(it) } }
    private val covers: Map<String, ByteArray> by lazy {
        mapOf(
            COMIC_ID to drawCover(COMIC_TITLE, 210f),
            NOVEL_ID to drawCover(NOVEL_TITLE, 20f),
        )
    }
    private val novelTexts: List<String> by lazy {
        listOf(
            buildText(Random(SEED + 1), NOVEL_LONG_CHARACTERS),
            buildText(Random(SEED + 2), NOVEL_SHORT_CHARACTERS),
        )
    }

    /** Draws everything now, so a request during a measured run never waits for a canvas. */
    fun warm() {
        check(pages.size == PAGES_PER_CHAPTER && covers.isNotEmpty() && novelTexts.size == novelChapterIds.size)
    }

    /** The JPEG of the comic page at [index], or null when the chapter has no such page. */
    fun page(index: Int): ByteArray? = if (index in 0 until PAGES_PER_CHAPTER) pages[index] else null

    /** The JPEG cover of the title [id], or null for an id the source does not have. */
    fun cover(id: String): ByteArray? = covers[id]

    /** The text of the novel chapter [chapterId], or null for an id the source does not have. */
    fun novelText(chapterId: String): String? = novelChapterIds.indexOf(chapterId).takeIf { it >= 0 }?.let { novelTexts[it] }

    /** The source's code: the template with its words filled in for the server at [origin]. */
    fun sourceCode(
        template: String,
        origin: String,
    ): String {
        val words =
            mapOf(
                "__ORIGIN__" to origin,
                "__PAGE_COUNT__" to PAGES_PER_CHAPTER.toString(),
                "__COMIC_TITLE__" to COMIC_TITLE,
                "__NOVEL_TITLE__" to NOVEL_TITLE,
                "__NOVEL_CHAPTER_ONE__" to NOVEL_CHAPTER_ONE,
                "__NOVEL_CHAPTER_TWO__" to NOVEL_CHAPTER_TWO,
            )
        val filled = words.entries.fold(template) { code, (word, value) -> code.replace(word, value) }
        check(!UNFILLED.containsMatchIn(filled)) { "The fixture source still has a word to fill in: ${UNFILLED.find(filled)?.value}" }
        return filled
    }

    private val UNFILLED = Regex("__[A-Z_]+__")

    /** The repository's `versioning.json` for a source whose code hashes to [sourceSha256]. The host is the only one it may reach. */
    fun manifest(sourceSha256: String): String {
        val source =
            JSONObject()
                .put("id", SOURCE_ID)
                .put("name", SOURCE_NAME)
                .put("version", "1.0.0")
                .put("medium", "both")
                .put("description", "Generated pages and text, for benchmarks only.")
                .put("capabilities", JSONArray())
                .put("language", "en")
                .put("sha256", sourceSha256)
                .put("hosts", JSONArray().put(LOOPBACK_HOST))
        return JSONObject().put("sources", JSONArray().put(source)).toString()
    }

    /** The lower case hex SHA-256 of [bytes], the digest a repository publishes for a source. */
    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The only host the fixture source declares and the server listens on. */
    const val LOOPBACK_HOST = "127.0.0.1"

    private fun hsv(
        hue: Float,
        saturation: Float,
        value: Float,
    ): Int = Color.HSVToColor(floatArrayOf(hue % 360f, saturation, value))

    private fun jpeg(
        bitmap: Bitmap,
        quality: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream(bitmap.width * bitmap.height / BYTES_PER_JPEG_PIXEL_GUESS)
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) { "The bitmap did not compress to JPEG" }
        return out.toByteArray()
    }

    private const val BYTES_PER_JPEG_PIXEL_GUESS = 12

    private fun drawPage(index: Int): ByteArray {
        val shape = shapeOf(index)
        val random = Random(SEED + index)
        val bitmap = Bitmap.createBitmap(shape.width, shape.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val hue = random.nextFloat() * 360f
            paint.shader =
                LinearGradient(
                    0f,
                    0f,
                    0f,
                    shape.height.toFloat(),
                    hsv(hue, 0.25f, 0.97f),
                    hsv(hue + 40f, 0.45f, 0.8f),
                    Shader.TileMode.CLAMP,
                )
            canvas.drawRect(0f, 0f, shape.width.toFloat(), shape.height.toFloat(), paint)
            paint.shader = null
            drawPanels(canvas, paint, shape, random, hue)
            drawNumber(canvas, paint, shape, index)
            return jpeg(bitmap, PAGE_QUALITY)
        } finally {
            bitmap.recycle()
        }
    }

    // Panels give the picture edges and flat areas to compress, as a page of a real comic has.
    private fun drawPanels(
        canvas: Canvas,
        paint: Paint,
        shape: PageShape,
        random: Random,
        hue: Float,
    ) {
        val frame = RectF()
        repeat(shape.height / PANEL_SPACING_PX) {
            val width = shape.width * (0.25f + random.nextFloat() * 0.4f)
            val height = 90f + random.nextFloat() * 260f
            val left = random.nextFloat() * (shape.width - width)
            val top = random.nextFloat() * (shape.height - height)
            frame.set(left, top, left + width, top + height)
            paint.style = Paint.Style.FILL
            paint.color = hsv(hue + random.nextFloat() * 120f, 0.55f, 0.55f + random.nextFloat() * 0.4f)
            canvas.drawRoundRect(frame, PANEL_CORNER, PANEL_CORNER, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = PANEL_STROKE
            paint.color = Color.BLACK
            canvas.drawRoundRect(frame, PANEL_CORNER, PANEL_CORNER, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private const val PANEL_CORNER = 18f
    private const val PANEL_STROKE = 6f

    // The page number is the 1 based number the reader shows, large, so a screenshot says which page it is. A strip also
    // carries its height every 1,000 pixels, so a screenshot of the middle of one says where in it.
    private fun drawNumber(
        canvas: Canvas,
        paint: Paint,
        shape: PageShape,
        index: Int,
    ) {
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = min(shape.width, shape.height) * 0.3f
        val baseline = shape.height / 2f - (paint.descent() + paint.ascent()) / 2f
        val label = (index + 1).toString()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = NUMBER_STROKE
        paint.color = Color.BLACK
        canvas.drawText(label, shape.width / 2f, baseline, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawText(label, shape.width / 2f, baseline, paint)
        if (shape != PageShape.Strip) return
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = STRIP_MARK_SIZE
        paint.color = Color.BLACK
        for (y in STRIP_MARK_EVERY_PX until shape.height step STRIP_MARK_EVERY_PX) {
            canvas.drawText("p${index + 1} y$y", STRIP_MARK_X, y.toFloat(), paint)
        }
    }

    private const val NUMBER_STROKE = 14f
    private const val STRIP_MARK_SIZE = 40f
    private const val STRIP_MARK_X = 24f

    private fun drawCover(
        title: String,
        hue: Float,
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(COVER_WIDTH, COVER_HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader =
                LinearGradient(0f, 0f, 0f, COVER_HEIGHT.toFloat(), hsv(hue, 0.6f, 0.9f), hsv(hue + 50f, 0.7f, 0.5f), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, COVER_WIDTH.toFloat(), COVER_HEIGHT.toFloat(), paint)
            paint.shader = null
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            paint.color = Color.WHITE
            paint.textSize = COVER_TEXT_SIZE
            canvas.drawText(title, COVER_WIDTH / 2f, COVER_HEIGHT / 2f, paint)
            return jpeg(bitmap, COVER_QUALITY)
        } finally {
            bitmap.recycle()
        }
    }

    private const val COVER_WIDTH = 300
    private const val COVER_HEIGHT = 450
    private const val COVER_TEXT_SIZE = 34f

    // Paragraphs of 200 to 370 characters, so 200,000 characters is about 700 of them, separated by a blank line as the
    // reader's paragraph splitting expects. The last one is cut at the exact length.
    private fun buildText(
        random: Random,
        totalCharacters: Int,
    ): String {
        val out = StringBuilder(totalCharacters + PARAGRAPH_MIN)
        while (out.length < totalCharacters) {
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(paragraph(random, PARAGRAPH_MIN + random.nextInt(PARAGRAPH_SPAN)))
        }
        out.setLength(totalCharacters)
        return out.toString()
    }

    private fun paragraph(
        random: Random,
        length: Int,
    ): String {
        val out = StringBuilder(length + SENTENCE_WORD_SPAN * LONGEST_WORD)
        while (out.length < length) {
            if (out.isNotEmpty()) out.append(' ')
            out.append(sentence(random))
        }
        return out.toString()
    }

    private const val LONGEST_WORD = 12

    private fun sentence(random: Random): String {
        val count = SENTENCE_MIN_WORDS + random.nextInt(SENTENCE_WORD_SPAN)
        val out = StringBuilder()
        for (position in 0 until count) {
            if (position > 0) out.append(' ')
            val word =
                if (position % LINK_WORD_EVERY ==
                    1
                ) {
                    LINK_WORDS[random.nextInt(LINK_WORDS.size)]
                } else {
                    WORDS[random.nextInt(WORDS.size)]
                }
            out.append(if (position == 0) word.replaceFirstChar { it.uppercaseChar() } else word)
        }
        return out.append('.').toString()
    }

    private val WORDS =
        listOf(
            "amber",
            "harbor",
            "lantern",
            "river",
            "stone",
            "quiet",
            "morning",
            "window",
            "garden",
            "shadow",
            "winter",
            "letter",
            "bridge",
            "candle",
            "meadow",
            "thunder",
            "mirror",
            "orchard",
            "pocket",
            "silver",
            "whisper",
            "journey",
            "kettle",
            "compass",
            "valley",
            "feather",
            "engine",
            "blanket",
            "market",
            "signal",
            "island",
            "carpet",
            "violet",
            "anchor",
            "bottle",
            "cabinet",
            "dragon",
            "echo",
            "forest",
            "glimmer",
            "hollow",
            "ivory",
            "jungle",
            "kingdom",
            "ladder",
            "marble",
            "needle",
            "ocean",
        )

    private val LINK_WORDS = listOf("the", "and", "of", "over", "under", "with", "by", "a")
}
