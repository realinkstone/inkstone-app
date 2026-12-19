package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.BorderCrop
import moe.boundless.core.model.reader.CropInsets
import moe.boundless.core.model.reader.PageBackgroundSample

/**
 * The border scans of the pages recently read, kept for the last [BorderCrop.MAX_CACHED_CHAPTERS] chapters touched so a page scrolled
 * past and back is not scanned again. A scan that found nothing is kept too (as null), so a page that cannot be scanned is asked once.
 */
internal class CropCache(
    private val maxChapters: Int = BorderCrop.MAX_CACHED_CHAPTERS,
) {
    private val byChapter = LinkedHashMap<String, HashMap<Int, CropInsets?>>(INITIAL, LOAD, true)

    /** Whether [page] of [chapterId] has been scanned. */
    fun has(
        chapterId: String,
        page: Int,
    ): Boolean = byChapter[chapterId]?.containsKey(page) == true

    /** The scan of [page], or null when none was found or none was made. */
    fun get(
        chapterId: String,
        page: Int,
    ): CropInsets? = byChapter[chapterId]?.get(page)

    /** Notes that [chapterId] is being read, so the oldest chapter is the one to go. */
    fun touch(chapterId: String) {
        byChapter.getOrPut(chapterId) { HashMap() }
        while (byChapter.size > maxChapters) byChapter.remove(byChapter.keys.first())
    }

    /** Keeps the result of a scan unless its chapter has aged out meanwhile. */
    fun put(
        chapterId: String,
        page: Int,
        insets: CropInsets?,
    ) {
        byChapter[chapterId]?.put(page, insets)
    }

    private companion object {
        const val INITIAL = 4
        const val LOAD = 0.75f
    }
}

/** The edge colours of the pages recently read, least recently used dropped past [PageBackgroundSample.MAX_CACHED]. */
internal class SampleCache(
    private val max: Int = PageBackgroundSample.MAX_CACHED,
) {
    private val colors = LinkedHashMap<String, Int?>(INITIAL, LOAD, true)

    /** Whether [key] has been sampled. */
    fun has(key: String): Boolean = colors.containsKey(key)

    /** The colour of [key], or null when none was found or none was made. */
    fun get(key: String): Int? = colors[key]

    /** Keeps [color], dropping the oldest entry past the limit. */
    fun put(
        key: String,
        color: Int?,
    ) {
        colors[key] = color
        while (colors.size > max) colors.remove(colors.keys.first())
    }

    private companion object {
        const val INITIAL = 16
        const val LOAD = 0.75f
    }
}
