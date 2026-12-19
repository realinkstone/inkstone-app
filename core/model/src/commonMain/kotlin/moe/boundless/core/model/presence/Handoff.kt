package moe.boundless.core.model.presence

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.library.ReadingSession
import kotlin.math.roundToInt

/**
 * What Handoff carries to the owner's other device (the Flutter `HandoffService` payload): the chapter being read, flat and small. The
 * keys on the wire are the single letters of the Flutter app, so a copy of either app can pick up what the other offers.
 */
public data class HandoffPayload(
    /** The source id (`e`). */
    val sourceId: String,
    /** The title id (`m`). */
    val mangaId: String,
    /** The chapter id (`c`). */
    val chapterId: String,
    /** The chapter's place in the list (`i`). */
    val chapterIndex: Int,
    /** How far into the chapter, 0 to 1, to the thousandth (`p`). */
    val progress: Double,
    /** The title, cut short (`t`). Null when the payload had to drop it to fit. */
    val title: String?,
    /** The source's name, cut short (`s`), or null. */
    val sourceLabel: String?,
    /** Whether the title is a novel (`n`). */
    val isNovel: Boolean,
)

/** Building and reading the Handoff payload. Pure. */
public object HandoffPayloads {
    /** The source id of the Local source, whose files do not exist on the other device. */
    public const val LOCAL_SOURCE_ID: String = "local"

    /** The userInfo of a Handoff activity is limited to about a kilobyte, so stay well under it. */
    public const val MAX_BYTES: Int = 900

    /** A move of progress smaller than this on one chapter is not offered again. */
    public const val MIN_PROGRESS_STEP: Double = 0.02

    private const val MAX_TITLE_CHARS = 48
    private const val MAX_SOURCE_CHARS = 24
    private const val THOUSANDTHS = 1000.0
    private val titleSteps = listOf(MAX_TITLE_CHARS, 32, 16, 8)

    /** The payload for [session], or null when it should not be offered: no chapter id, a local file, or too big even cut down. */
    public fun of(session: ReadingSession): HandoffPayload? {
        val chapterId = session.chapterId
        if (chapterId.isEmpty()) return null
        if (session.series.sourceId == LOCAL_SOURCE_ID || ServerSourceIds.isServer(session.series.sourceId)) return null
        val progress = if (session.progressFraction.isFinite()) session.progressFraction.coerceIn(0.0, 1.0) else 0.0
        val base =
            HandoffPayload(
                sourceId = session.series.sourceId,
                mangaId = session.series.mangaId,
                chapterId = chapterId,
                chapterIndex = session.chapterIndex,
                progress = (progress * THOUSANDTHS).roundToInt() / THOUSANDTHS,
                title = clip(session.title, MAX_TITLE_CHARS),
                sourceLabel = clip(session.sourceLabel, MAX_SOURCE_CHARS),
                isNovel = session.isNovel,
            )
        if (size(base) <= MAX_BYTES) return base
        // Over the limit: the source name goes first, then the title is cut harder and harder.
        val withoutSource = base.copy(sourceLabel = null)
        for (chars in titleSteps) {
            val candidate = withoutSource.copy(title = clip(session.title, chars))
            if (size(candidate) <= MAX_BYTES) return candidate
        }
        return null
    }

    /** Whether [next] is worth offering after [last]: another chapter, or progress that moved by [MIN_PROGRESS_STEP] or more. */
    public fun worthRepublishing(
        last: HandoffPayload?,
        next: HandoffPayload,
    ): Boolean {
        if (last == null) return true
        if (last.sourceId != next.sourceId || last.mangaId != next.mangaId || last.chapterId != next.chapterId) return true
        return kotlin.math.abs(next.progress - last.progress) >= MIN_PROGRESS_STEP
    }

    /** The place a payload arriving from the other device points at. Null for one without a source, title and chapter. */
    public fun target(
        sourceId: String?,
        mangaId: String?,
        chapterId: String?,
        chapterIndex: Int,
        progress: Double?,
        title: String?,
        sourceLabel: String?,
        isNovel: Boolean,
    ): HandoffTarget? {
        if (sourceId.isNullOrEmpty() || mangaId.isNullOrEmpty() || chapterId.isNullOrEmpty()) return null
        if (sourceId == LOCAL_SOURCE_ID || ServerSourceIds.isServer(sourceId)) return null
        return HandoffTarget(
            series = SeriesRef(sourceId, mangaId),
            chapterId = chapterId,
            chapterIndex = chapterIndex,
            progress = progress?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0),
            title = title?.takeIf { it.isNotEmpty() },
            sourceLabel = sourceLabel?.takeIf { it.isNotEmpty() },
            isNovel = isNovel,
        )
    }

    // The userInfo is a plist, which is UTF-16 as soon as one character is not ASCII; the size is that of the JSON the Flutter app counts.
    private fun size(payload: HandoffPayload): Int {
        val json = json(payload)
        return if (json.any { it.code > ASCII_MAX }) json.length * 2 else json.length
    }

    private fun json(payload: HandoffPayload): String =
        buildString {
            append("{\"e\":\"").append(payload.sourceId).append("\",\"m\":\"").append(payload.mangaId)
            append("\",\"c\":\"").append(payload.chapterId).append("\",\"i\":").append(payload.chapterIndex)
            append(",\"p\":").append(payload.progress)
            payload.title?.let { append(",\"t\":\"").append(it).append('"') }
            payload.sourceLabel?.let { append(",\"s\":\"").append(it).append('"') }
            append(",\"n\":").append(payload.isNovel).append('}')
        }

    // Cut by characters, never in the middle of a surrogate pair, and without trailing space.
    private fun clip(
        value: String,
        maxChars: Int,
    ): String {
        var count = 0
        var end = 0
        while (end < value.length && count < maxChars) {
            end += if (value[end].isHighSurrogate() && end + 1 < value.length) 2 else 1
            count++
        }
        return value.substring(0, end).trimEnd()
    }

    private const val ASCII_MAX = 127
}

/** Where the other device was reading, for the shell to open. */
public data class HandoffTarget(
    val series: SeriesRef,
    val chapterId: String,
    val chapterIndex: Int,
    /** Where the other device was in the chapter, or null when it did not say. */
    val progress: Double?,
    val title: String?,
    val sourceLabel: String?,
    val isNovel: Boolean,
)
