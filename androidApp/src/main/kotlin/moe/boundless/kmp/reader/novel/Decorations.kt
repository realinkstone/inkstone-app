package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseDecoration
import moe.boundless.core.model.reader.novel.ProseMatch
import kotlin.math.roundToInt

/** How the underline of a mark is drawn. */
internal data class UnderlineLook(
    val argb: Int,
    val wavy: Boolean,
)

/** What a run of text with several decorations looks like: a background, an underline, both or neither. */
internal data class RunLook(
    /** The fill behind the characters as ARGB, or 0 for none. */
    val background: Int,
    val underline: UnderlineLook?,
) {
    /** Whether the run is drawn at all. */
    val isPlain: Boolean get() = background == 0 && underline == null
}

/**
 * The marks and the find hits of a chapter as the decorations the shared `ProseDecorations.runs` cuts a paragraph by, and the look a
 * cut run gets (ported from `_decorationsOf`, `ProseDecoration.textStyle` and `FindDecoration`). A decoration only ever paints, so a
 * decorated paragraph measures exactly as a plain one. Where several cover a run, a later one is laid over an earlier one: marks in
 * the order they were made, then the find hits, the current hit last. Pure.
 */
internal object Decorations {
    /** The tag of every find hit but the current one. */
    const val HIT_TAG: String = "find"

    /** The tag of the hit the reader is on. */
    const val CURRENT_TAG: String = "find-current"

    /** The tag of the sentence Read Aloud is saying. */
    const val READING_TAG: String = "reading"

    private const val MARK_PREFIX = "mark:"
    private const val BYTE = 255.0
    private const val ALPHA_SHIFT = 24
    private const val RGB_MASK = 0x00FFFFFF
    private const val MARK_ALPHA_LIGHT = 0.38
    private const val MARK_ALPHA_DARK = 0.45
    private const val HIT_ALPHA_LIGHT = 0.45
    private const val HIT_ALPHA_DARK = 0.5
    private const val CURRENT_ALPHA = 0.82
    private const val HIT_RGB = 0xFFC107
    private const val CURRENT_RGB = 0xFF6A00
    private const val READING_RGB = 0x7B6CFF
    private const val READING_ALPHA_LIGHT = 0.30
    private const val READING_ALPHA_DARK = 0.42

    /** The tag of the decoration of mark [id]. */
    fun markTag(id: String): String = MARK_PREFIX + id

    /** The mark id [tag] stands for, or null for a find tag. */
    fun markIdOf(tag: String): String? = if (tag.startsWith(MARK_PREFIX)) tag.substring(MARK_PREFIX.length) else null

    /** [rgb] with an alpha byte of [alpha] times 255. */
    fun withAlpha(
        rgb: Int,
        alpha: Double,
    ): Int = ((alpha * BYTE).roundToInt() shl ALPHA_SHIFT) or (rgb and RGB_MASK)

    /**
     * The decorations of each paragraph that holds a mark or a hit. A mark whose text can no longer be found is not drawn, and a
     * bookmark is never a decoration. Marks are laid in the order they were made, hits after them.
     */
    fun ofChapter(
        paragraphs: List<String>,
        marks: List<NovelMark>,
        matches: List<ProseMatch>,
        currentMatch: Int,
        reading: ReadingRange? = null,
    ): Map<Int, List<ProseDecoration>> {
        if (marks.isEmpty() && matches.isEmpty() && reading == null) return emptyMap()
        val out = HashMap<Int, MutableList<ProseDecoration>>()
        if (marks.isNotEmpty()) {
            val ordered = marks.filter { it.kind != MarkKind.Bookmark }.sortedBy { it.createdAtEpochMillis }
            for (placement in MarkAnchors.place(paragraphs, ordered)) {
                val span = placement.span ?: continue
                out.getOrPut(span.paragraph) { ArrayList() }.add(ProseDecoration(span.start, span.end, markTag(placement.mark.id)))
            }
        }
        for ((i, match) in matches.withIndex()) {
            val tag = if (i == currentMatch) CURRENT_TAG else HIT_TAG
            out.getOrPut(match.paragraph) { ArrayList() }.add(ProseDecoration(match.start, match.end, tag))
        }
        // The sentence being read goes over everything else.
        if (reading != null && reading.end > reading.start) {
            out.getOrPut(reading.paragraph) { ArrayList() }.add(ProseDecoration(reading.start, reading.end, READING_TAG))
        }
        return out
    }

    /** The look of a run covered by [tags] on a page that is dark ([darkPage]) or light. A tag of a mark not in [marks] is ignored. */
    fun look(
        tags: List<String>,
        marks: Map<String, NovelMark>,
        darkPage: Boolean,
    ): RunLook {
        var background = 0
        var underline: UnderlineLook? = null
        for (tag in tags) {
            when (tag) {
                HIT_TAG -> {
                    background = withAlpha(HIT_RGB, if (darkPage) HIT_ALPHA_DARK else HIT_ALPHA_LIGHT)
                }

                CURRENT_TAG -> {
                    background = withAlpha(CURRENT_RGB, CURRENT_ALPHA)
                }

                READING_TAG -> {
                    background = withAlpha(READING_RGB, if (darkPage) READING_ALPHA_DARK else READING_ALPHA_LIGHT)
                }

                else -> {
                    val mark = markIdOf(tag)?.let { marks[it] } ?: continue
                    when (mark.style) {
                        MarkStyle.Highlighter -> {
                            background = withAlpha(mark.color.argb, if (darkPage) MARK_ALPHA_DARK else MARK_ALPHA_LIGHT)
                        }

                        MarkStyle.Underline -> {
                            underline = UnderlineLook(mark.color.argb or (0xFF shl ALPHA_SHIFT), wavy = false)
                        }

                        MarkStyle.WavyUnderline -> {
                            underline = UnderlineLook(mark.color.argb or (0xFF shl ALPHA_SHIFT), wavy = true)
                        }
                    }
                }
            }
        }
        return RunLook(background, underline)
    }

    /** The id of the mark under [offset] of a text decorated with [decorations], the latest laid one first, or null. */
    fun markAt(
        decorations: List<ProseDecoration>,
        offset: Int,
    ): String? {
        for (i in decorations.indices.reversed()) {
            val d = decorations[i]
            if (offset >= d.start && offset < d.end) markIdOf(d.tag)?.let { return it }
        }
        return null
    }
}
