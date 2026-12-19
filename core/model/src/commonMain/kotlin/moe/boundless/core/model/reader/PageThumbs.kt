package moe.boundless.core.model.reader

/** How big the thumbnails of the chapter sheet's Pages tab are (the Flutter `PageThumbSize`, stored by name). */
public enum class PageThumbSize(
    /** The widest a thumbnail may grow, in dp or points, before another column is added. */
    public val maxTileWidth: Double,
) {
    Small(90.0),
    Medium(120.0),
    Large(170.0),
}

/** The shape of a Pages tab thumbnail (the Flutter `PageThumbAspect`, stored by name). */
public enum class PageThumbAspect(
    /** Width over height. */
    public val ratio: Double,
) {
    Tall(0.55),
    Portrait(0.7),
    Square(1.0),
}
