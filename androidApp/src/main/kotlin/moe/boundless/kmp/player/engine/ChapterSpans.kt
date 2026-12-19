package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.Chapter
import androidx.media3.extractor.metadata.id3.ChapterFrame
import moe.boundless.core.model.video.ChapterSpan

/** The chapters a stream or a file carries, as the detection of openings, endings and recaps reads them. */
@OptIn(UnstableApi::class)
internal object ChapterSpans {
    /** The chapters in [metadata]: a container's own (Matroska) and ID3 chapter frames. */
    fun of(metadata: Metadata?): List<ChapterSpan> {
        if (metadata == null) return emptyList()
        return (0 until metadata.length()).mapNotNull { span(metadata[it]) }
    }

    /** The chapters on the formats of [tracks], where a container puts the metadata it read. */
    fun of(tracks: Tracks): List<ChapterSpan> =
        tracks.groups.flatMap { group -> (0 until group.length).flatMap { of(group.getTrackFormat(it).metadata) } }

    // An ID3 chapter without a title frame is named by its id, which fansub files often set to "OP" or "ED".
    private fun span(entry: Metadata.Entry): ChapterSpan? {
        if (entry !is Chapter) return null
        val title = entry.title?.value ?: (entry as? ChapterFrame)?.chapterId.orEmpty()
        return ChapterSpan(title, entry.startTimeMs / MS, entry.endTimeMs / MS)
    }

    private const val MS = 1000.0
}
