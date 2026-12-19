package moe.boundless.core.model.design

/** How a source's catalog is laid out in Browse (the Flutter `BrowseLayout`). */
public enum class BrowseLayout(
    /** The Flutter enum name, kept so a Flutter backup restores the layout. */
    public val storedName: String,
) {
    /** One grid under a pill row that switches between the feeds the source declares. */
    TopBar("topBar"),

    /** Every declared feed at once, each a titled row of covers stacked down the page. The Flutter default, labelled List. */
    Sectioned("sectioned"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The layout of a fresh install. */
        public val Default: BrowseLayout = Sectioned

        /** The layout stored as [name], or [Default] for an unknown name or null. */
        public fun parse(name: String?): BrowseLayout = entries.firstOrNull { it.storedName == name } ?: Default
    }
}

/** Which side of Browse opens first: the merged All Sources page or the list of sources. */
public enum class BrowseStart(
    public val storedName: String,
) {
    /** All Sources when two or more sources are switched on, else Sources. */
    Automatic("automatic"),
    AllSources("allSources"),
    Sources("sources"),
    ;

    public companion object {
        public val Default: BrowseStart = Automatic

        public fun parse(name: String?): BrowseStart = entries.firstOrNull { it.storedName == name } ?: Default
    }

    /** Whether Browse opens on All Sources, given how many sources are switched on and whether the page is shown at all. */
    public fun opensAllSources(
        enabledSources: Int,
        allSourcesShown: Boolean,
    ): Boolean =
        allSourcesShown &&
            when (this) {
                Automatic -> enabledSources >= 2
                AllSources -> true
                Sources -> false
            }
}
