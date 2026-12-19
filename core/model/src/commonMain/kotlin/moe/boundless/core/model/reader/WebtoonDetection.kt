package moe.boundless.core.model.reader

/**
 * A cheap, bounded guess at "is this chapter a webtoon style long strip" from a handful of its own pages' real aspect
 * ratios. Never a prefetch of the whole chapter: the platform peeks the dimensions of at most four pages from the picture
 * header (ImageIO, BitmapFactory bounds), and this decides. Ported from `webtoon_detector.dart`.
 */
public object WebtoonDetection {
    /** The first page is a frequent banner or credits page, so sampling starts at the second. */
    public const val SKIP_LEADING_PAGES: Int = 1

    /** How many pages are sampled. */
    public const val SAMPLE_COUNT: Int = 4

    /**
     * A normal page reads about 0.65 to 0.75 width over height; a strip page is well under 0.5. Kept conservative, because
     * calling an ordinary paged comic a strip is more disruptive than the reverse.
     */
    public const val TALL_ASPECT_THRESHOLD: Double = 0.45

    /** The page indices to sample in a chapter of [pageCount] pages, or empty when there are too few to say. */
    public fun sampleIndices(pageCount: Int): List<Int> {
        if (pageCount <= SKIP_LEADING_PAGES) return emptyList()
        val indices = (SKIP_LEADING_PAGES until pageCount).take(SAMPLE_COUNT)
        return if (indices.size < 2) emptyList() else indices
    }

    /** Null on fewer than two real samples (not enough to say either way), else whether the median aspect reads as tall. */
    public fun classify(aspects: List<Double>): Boolean? {
        if (aspects.size < 2) return null
        val sorted = aspects.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        return median <= TALL_ASPECT_THRESHOLD
    }
}
