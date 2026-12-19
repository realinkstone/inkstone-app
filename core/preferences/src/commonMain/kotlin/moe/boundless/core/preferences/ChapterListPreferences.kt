package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize

/**
 * What a series page's chapter list and the reader's chapter sheet remember between visits. One setting for every title, as in
 * the Flutter app: Hide Read is the same switch on both, and the Pages tab of the reader's sheet keeps its thumbnail options here.
 */
public data class ChapterListSettings(
    /** Hide chapters the reader finished, keeping the one they will resume at. */
    val hideRead: Boolean = false,
    /** Show one chapter per number when a source lists the same number twice. */
    val mergeDuplicates: Boolean = false,
    /** Highest number first. The default, because the newest chapter is what most readers open a series for. */
    val newestFirst: Boolean = true,
    /** Chapters as a grid of cells instead of rows, where the page is wide enough. */
    val grid: Boolean = false,
    /** How big the thumbnails of the reader's Pages tab are. */
    val pageThumbSize: PageThumbSize = PageThumbSize.Medium,
    /** The shape of the thumbnails of the reader's Pages tab. */
    val pageThumbAspect: PageThumbAspect = PageThumbAspect.Portrait,
)

/** Reads and writes [ChapterListSettings]. The series page observes it, so a switch changed there applies to every title. */
public interface ChapterListPreferences {
    /** The settings now and after every change. */
    public val settings: Flow<ChapterListSettings>

    /** Turns hiding of read chapters on or off for every title. */
    public suspend fun setHideRead(enabled: Boolean)

    /** Turns merging of duplicate chapter numbers on or off for every title. */
    public suspend fun setMergeDuplicates(enabled: Boolean)

    /** Shows the chapters as a grid (true) or as rows (false) for every title, where the page is wide. */
    public suspend fun setGrid(enabled: Boolean)

    /** Chooses the highest number first (true) or the lowest first (false) for every title. */
    public suspend fun setNewestFirst(enabled: Boolean)

    /** Chooses the thumbnail size of the reader's Pages tab for every title. */
    public suspend fun setPageThumbSize(size: PageThumbSize)

    /** Chooses the thumbnail shape of the reader's Pages tab for every title. */
    public suspend fun setPageThumbAspect(aspect: PageThumbAspect)
}
