package moe.boundless.kmp.player.logic

/** The aspect ratio the picture in picture window is given. The system accepts 1:2.39 to 2.39:1 and throws outside it. */
internal data class PipRatio(
    val width: Int,
    val height: Int,
) {
    companion object {
        private const val MAX_RATIO = 2.39
        val Default = PipRatio(16, 9)

        /** The ratio of a video of [videoWidth] by [videoHeight] (pixel ratio applied by the caller), held inside what the system allows. */
        fun of(
            videoWidth: Int,
            videoHeight: Int,
        ): PipRatio {
            if (videoWidth <= 0 || videoHeight <= 0) return Default
            val ratio = videoWidth.toDouble() / videoHeight
            return when {
                ratio > MAX_RATIO -> PipRatio(MAX_RATIO_NUMERATOR, MAX_RATIO_DENOMINATOR)
                ratio < 1.0 / MAX_RATIO -> PipRatio(MAX_RATIO_DENOMINATOR, MAX_RATIO_NUMERATOR)
                else -> PipRatio(videoWidth, videoHeight)
            }
        }

        private const val MAX_RATIO_NUMERATOR = 239
        private const val MAX_RATIO_DENOMINATOR = 100
    }
}
