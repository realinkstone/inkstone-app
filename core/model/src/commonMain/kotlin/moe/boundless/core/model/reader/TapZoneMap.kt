package moe.boundless.core.model.reader

/** What a resolved tap zone hit means, before a reader maps it onto its own page turn, scroll or chapter boundary. */
public enum class TapAction {
    Backward,
    Forward,
    ToggleChrome,
}

/**
 * The tap zone presets, as fractions of the viewer (0 to 1), checked in declaration order, first match wins. They are the
 * exact regions of Mihon's `ViewerNavigation` as the React Native app and the Flutter app ported them, edges layout's two
 * separate forward regions included, so a reader's muscle memory carries over. Disabled has no regions: every tap toggles
 * the chrome.
 */
public object TapZoneMap {
    private class Region(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double,
        val action: TapAction,
    )

    private val regions: Map<TapZones, List<Region>> =
        mapOf(
            TapZones.DefaultZones to
                listOf(
                    Region(0.0, 0.0, THIRD, 1.0, TapAction.Backward),
                    Region(TWO_THIRDS, 0.0, 1.0, 1.0, TapAction.Forward),
                ),
            TapZones.LShaped to
                listOf(
                    Region(0.0, 0.33, 0.33, 0.66, TapAction.Backward),
                    Region(0.0, 0.0, 1.0, 0.33, TapAction.Backward),
                    Region(0.66, 0.33, 1.0, 0.66, TapAction.Forward),
                    Region(0.0, 0.66, 1.0, 1.0, TapAction.Forward),
                ),
            TapZones.KindleInspired to
                listOf(
                    Region(0.33, 0.33, 1.0, 1.0, TapAction.Forward),
                    Region(0.0, 0.33, 0.33, 1.0, TapAction.Backward),
                ),
            TapZones.Edges to
                listOf(
                    Region(0.0, 0.0, 0.33, 1.0, TapAction.Forward),
                    Region(0.33, 0.66, 0.66, 1.0, TapAction.Backward),
                    Region(0.66, 0.0, 1.0, 1.0, TapAction.Forward),
                ),
            TapZones.RightAndLeft to
                listOf(
                    Region(0.0, 0.0, 0.33, 1.0, TapAction.Backward),
                    Region(0.66, 0.0, 1.0, 1.0, TapAction.Forward),
                ),
        )

    /**
     * The action under a tap at ([xFraction], [yFraction]) of the viewer, or null for the chrome toggle (outside every region
     * of [layout], or [TapZones.Disabled]). [invertHorizontal] mirrors the x span of each region before the hit test, not the
     * tapped point, so an asymmetric layout (edges, Kindle inspired) mirrors whole rather than swapping previous and next.
     */
    public fun resolve(
        layout: TapZones,
        xFraction: Double,
        yFraction: Double,
        invertHorizontal: Boolean,
    ): TapAction? {
        val list = regions[layout] ?: return null
        for (r in list) {
            val x1 = if (invertHorizontal) 1 - r.x2 else r.x1
            val x2 = if (invertHorizontal) 1 - r.x1 else r.x2
            if (xFraction >= x1 && xFraction < x2 && yFraction >= r.y1 && yFraction < r.y2) return r.action
        }
        return null
    }

    private const val THIRD = 1.0 / 3.0
    private const val TWO_THIRDS = 2.0 / 3.0
}
