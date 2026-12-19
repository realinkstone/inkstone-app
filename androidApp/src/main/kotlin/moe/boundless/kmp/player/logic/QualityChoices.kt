package moe.boundless.kmp.player.logic

/** One video rendition a stream carries, as the player reports it. A size or bitrate the stream does not give is 0. */
internal data class Rendition(
    val width: Int,
    val height: Int,
    val bitrate: Int,
    /** False when the device cannot decode it; such a rendition is never offered. */
    val supported: Boolean = true,
)

/**
 * One row of the Quality section. [height] is 0 for a rendition that reports no size; such rows are told apart by [bitrate], which is
 * then what the row forces. A sized row forces its height.
 */
internal data class QualityChoice(
    val height: Int,
    val bitrate: Int,
    val label: String,
) {
    val sized: Boolean get() = height > 0
}

internal object QualityChoices {
    private const val BITS_PER_MBPS = 1_000_000
    private const val BITS_PER_TENTH_MBPS = 100_000
    private const val TENTHS = 10
    private const val WHOLE_FROM_TENTHS = 100

    // A cropped 4K picture is under 2160 lines, so the names start a little lower.
    private const val UHD_4K = 2000
    private const val UHD_8K = 4000

    /**
     * The rows of the Quality section, tallest first. Renditions the device cannot decode are left out and one row stands for every
     * rendition of a height. A stream whose renditions report no size gets one row per bitrate, highest first. A stream with fewer than
     * two rows has nothing to choose, so the list is empty.
     */
    fun from(renditions: List<Rendition>): List<QualityChoice> {
        val usable = renditions.filter { it.supported && (it.height > 0 || it.bitrate > 0) }
        val sized = usable.filter { it.height > 0 }
        val choices = if (sized.isNotEmpty()) bySize(sized) else byBitrate(usable)
        return if (choices.size < 2) emptyList() else choices
    }

    /** "1080p"; "4K" from 2000 lines and "8K" from 4000. */
    fun label(height: Int): String =
        when {
            height >= UHD_8K -> "8K"
            height >= UHD_4K -> "4K"
            else -> "${height}p"
        }

    /** "2.5 Mbps", "3 Mbps", "12 Mbps": the bitrate to a tenth below 10 Mbps and whole above, never below 0.1. */
    fun mbps(bitrate: Int): String {
        val tenths = tenths(bitrate)
        if (tenths >= WHOLE_FROM_TENTHS) return "${(bitrate + BITS_PER_MBPS / 2) / BITS_PER_MBPS} Mbps"
        val part = tenths % TENTHS
        return if (part == 0) "${tenths / TENTHS} Mbps" else "${tenths / TENTHS}.$part Mbps"
    }

    private fun tenths(bitrate: Int): Int = ((bitrate + BITS_PER_TENTH_MBPS / 2) / BITS_PER_TENTH_MBPS).coerceAtLeast(1)

    private fun bySize(sized: List<Rendition>): List<QualityChoice> =
        sized
            .groupBy { it.height }
            .map { (height, same) -> QualityChoice(height, same.maxOf { it.bitrate }, label(height)) }
            .sortedByDescending { it.height }

    private fun byBitrate(usable: List<Rendition>): List<QualityChoice> =
        usable
            .filter { it.bitrate > 0 }
            .groupBy { mbps(it.bitrate) }
            .map { (label, same) -> QualityChoice(0, same.maxOf { it.bitrate }, label) }
            .sortedByDescending { it.bitrate }
}
