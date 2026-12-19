package moe.boundless.core.model.navigation

/**
 * The root tabs of the app. The five of the Flutter app (`TabIconKind`) show on a fresh install; the four after them are extras
 * the reader switches on in Settings, Navigation, and are hidden until then. More is the Settings hub: the installed sources, the
 * repository catalog and the per-source settings are screens reached from it, not tabs.
 */
public enum class AppTab(
    /**
     * The name a stored layout uses. It is the Flutter name, so a layout from a backup is a plain copy: More is `settings`
     * there.
     */
    public val storedName: String,
) {
    Library("library"),
    Browse("browse"),
    Search("search"),
    History("history"),
    More("settings"),

    /** The library's new chapters, newest first. Off until the reader turns it on. */
    Updates("updates"),

    /** When the next chapters of the library's titles are likely to land, predicted from each title's own releases. Off until turned on. */
    Upcoming("upcoming"),

    /** Reading statistics: time, chapters, streaks and habits. Off until turned on. */
    Stats("stats"),

    /** Community: boards, friends and guilds. Off until turned on; More opens the same page either way. */
    Community("community"),
    ;

    /**
     * Library and More can never be hidden, so a damaged layout cannot leave the reader without a way to their titles or to
     * the page that edits the layout.
     */
    public val alwaysShown: Boolean get() = this == Library || this == More

    /** Whether the tab is one of the extras, which a fresh install hides. */
    public val isOptional: Boolean get() = this in OffByDefault

    /** The stock tab order, and the way back from a stored name. */
    public companion object {
        /** Every tab in the order a fresh install lists them: the extras sit before More, which stays last. */
        public val Default: List<AppTab> = listOf(Library, Browse, Search, History, Updates, Upcoming, Stats, Community, More)

        /** The extras: hidden until the reader turns them on. */
        public val OffByDefault: Set<AppTab> = setOf(Updates, Upcoming, Stats, Community)

        /** The five tabs a fresh install shows, in order: the Flutter app's own. */
        public val Stock: List<AppTab> = Default.filterNot { it in OffByDefault }

        /** The tab stored under [name], or null for a name this build does not know. */
        public fun ofStoredName(name: String?): AppTab? = entries.firstOrNull { it.storedName == name }
    }
}
