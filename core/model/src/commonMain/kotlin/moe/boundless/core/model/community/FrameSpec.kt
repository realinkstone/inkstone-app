package moe.boundless.core.model.community

/**
 * How a frame is drawn, as numbers and colours, so Compose and SwiftUI draw the same thing. [ring] is the stroke colours from the
 * outside in (one colour is a flat ring, two or more are a gradient along the edge). [innerWidthDp] is 0 when there is no second
 * line. A [sweepMillis] above 0 means a slow light moves along the ring once per period; a UI with reduced motion draws it still.
 */
public data class FrameSpec(
    val frame: LookFrame,
    val ring: List<String>,
    val outerWidthDp: Float,
    val innerWidthDp: Float,
    val sweepMillis: Long,
) {
    /** Whether the frame draws anything at all. */
    public val visible: Boolean get() = ring.isNotEmpty()

    public companion object {
        private const val GOLD = "#D4AF37"
        private const val SILVER = "#C0C0C0"
        private const val BRONZE = "#CD7F32"
        private const val SHEEN_PERIOD = 4_000L
        private const val AURORA_PERIOD = 8_000L

        /** The spec of [look]'s frame, taking its colours from the look. */
        public fun of(look: Look): FrameSpec = of(look.frame, look.c0, look.c1)

        /** The spec of [frame] over the colours [c0] and [c1]. */
        public fun of(
            frame: LookFrame,
            c0: String,
            c1: String,
        ): FrameSpec =
            when (frame) {
                LookFrame.Plain -> FrameSpec(frame, emptyList(), 0f, 0f, 0)
                LookFrame.Edge -> FrameSpec(frame, listOf(c0), 1.5f, 0f, 0)
                LookFrame.Duo -> FrameSpec(frame, listOf(c0, c1), 2f, 1f, 0)
                LookFrame.Aurora -> FrameSpec(frame, listOf(c0, c1, c0), 2f, 0f, AURORA_PERIOD)
                LookFrame.Sheen -> FrameSpec(frame, listOf(c0, c1), 2f, 0f, SHEEN_PERIOD)
                LookFrame.Gold -> metal(frame, GOLD)
                LookFrame.Silver -> metal(frame, SILVER)
                LookFrame.Bronze -> metal(frame, BRONZE)
            }

        private fun metal(
            frame: LookFrame,
            hex: String,
        ) = FrameSpec(frame, listOf(hex), 2.5f, 1f, SHEEN_PERIOD)
    }
}
