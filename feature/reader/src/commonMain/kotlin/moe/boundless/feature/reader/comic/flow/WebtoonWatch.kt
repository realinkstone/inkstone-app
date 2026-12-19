package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.WebtoonDetection
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Auto Detect Webtoon: a title read in a paged layout whose pages are tall and thin is switched to a long strip. The decision
 * is `WebtoonDetection` (skip the first page, sample four, the median at most 0.45) over the aspects the renderer reports with
 * `PageDecoded`, so no page is fetched for it. It runs once per chapter load, only while the setting is on, the layout is not a
 * strip already and the title has no reading mode of its own, and it only ever turns a paged title into a strip: a thin sample
 * of a real strip must not flip it to pages. The answer is written as the title's own mode, which the reader's cycle button
 * clears again. Used on the lane only.
 */
internal class WebtoonWatch(
    private val host: ReaderHost,
    private val aspects: PageAspects,
) {
    private val judged = HashSet<String>()

    /** The book was replaced. */
    fun reset() {
        judged.clear()
    }

    /** A page of [chapter] decoded and its aspect is in [aspects]: judges the chapter once all of its samples are in. */
    suspend fun decoded(chapter: ComicChapter) {
        val id = chapter.chapterId
        if (id in judged) return
        val settings = host.current.comicSettings
        if (!settings.autoDetectWebtoon || settings.readingMode.isLongStrip) return
        val series = host.chapter.series
        if (host.settings.titleReadingModeOverrides.containsKey(ReaderSettings.titleKey(series.sourceId, series.mangaId))) return
        val indices = WebtoonDetection.sampleIndices(chapter.pages.size)
        if (indices.isEmpty()) return
        // A sample that has not decoded yet is waited for: a thin sample is no answer either way.
        val samples = indices.map { aspects.aspectOf(id, it) ?: return }
        judged += id
        if (WebtoonDetection.classify(samples) != true) return
        runDetached(onFailure = {}) {
            host.services.preferences.update { all ->
                // The reader may have chosen a mode for this title while the pages decoded: theirs stands.
                if (all.titleReadingModeOverrides.containsKey(ReaderSettings.titleKey(series.sourceId, series.mangaId))) {
                    all
                } else {
                    all.withTitleReadingModeOverride(series.sourceId, series.mangaId, ComicReadingMode.LongStrip)
                }
            }
        }
    }
}
