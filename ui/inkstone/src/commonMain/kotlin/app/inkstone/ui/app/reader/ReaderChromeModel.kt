package app.inkstone.ui.app.reader

/** One word in the dock's tool row: what it asks, what it says, and whether it is on (auto scroll playing, read aloud speaking). */
internal class ReaderTool(
    public val action: ReaderChromeAction,
    public val word: String,
    public val on: Boolean = false,
)

/**
 * The speeds a hold on Auto offers: the named [presets] (word and value), the one [chosen] if the speed is one of them, the speed
 * in words, and the values one step [slower] and [faster].
 */
internal class ReaderSpeed(
    public val presets: List<Pair<String, Double>>,
    public val chosen: Double?,
    public val label: String,
    public val slower: Double,
    public val faster: Double,
)

/** What the reader's controls show: where the reader is, and which of the controls apply. */
internal class ReaderChromeModel(
    public val title: String,
    public val chapter: String,
    public val page: Int,
    public val pages: Int,
    public val novel: Boolean,
    public val hasPrevious: Boolean = true,
    public val hasNext: Boolean = true,
    public val bookmarked: Boolean = false,
    public val autoScrolling: Boolean = false,
    public val incognito: Boolean = false,
    public val timeLeft: String? = null,
    public val clock: String? = null,
    public val battery: Int? = null,
    /** The share of the chapter read; a paged chapter's is worked out from [page] when null. */
    progress: Float? = null,
    /** The folio shows a percent (a novel, a strip) instead of a page of [pages]. */
    public val percent: Boolean = novel,
    tools: List<ReaderTool>? = null,
    /** A reader that runs on into the next chapter by itself has no chapter steps. */
    public val chapterSteps: Boolean = true,
    /** Right to left: the ruler fills from the right. */
    public val reverse: Boolean = false,
    public val showBookmark: Boolean = true,
    /** The dim line while the controls are hidden; hosts that draw their own information bar turn it off. */
    public val statusLine: Boolean = true,
    /** A tap on the folio opens the jump to page dialog. */
    public val opensJump: Boolean = false,
    /** Where one is, for a screen reader. */
    public val valueText: String? = null,
    /** The speed row a hold on Auto opens, or null where there is none. */
    public val speed: ReaderSpeed? = null,
    /** The share of the chapter translated while a translation runs, or null. */
    public val translating: Float? = null,
) {
    public val fraction: Float = progress ?: if (pages <= 1) 0f else ((page - 1).toFloat() / (pages - 1)).coerceIn(0f, 1f)

    public val tools: List<ReaderTool> =
        tools ?: if (novel) {
            listOf(
                ReaderTool(ReaderChromeAction.FontSmaller, "Aa\u2212"),
                ReaderTool(ReaderChromeAction.FontLarger, "Aa+"),
                ReaderTool(ReaderChromeAction.Find, "Find"),
                ReaderTool(ReaderChromeAction.AutoScroll, "Auto", autoScrolling),
                ReaderTool(ReaderChromeAction.Settings, "Settings"),
            )
        } else {
            listOf(
                ReaderTool(ReaderChromeAction.Chapters, "Chapters"),
                ReaderTool(ReaderChromeAction.Mode, "Mode"),
                ReaderTool(ReaderChromeAction.Direction, "Direction"),
                ReaderTool(ReaderChromeAction.AutoScroll, "Auto", autoScrolling),
                ReaderTool(ReaderChromeAction.Settings, "Settings"),
            )
        }
}

/** Each thing the controls can ask the reader to do. */
internal enum class ReaderChromeAction {
    Back,
    Bookmark,
    More,
    Previous,
    Next,
    AutoScroll,
    Mode,
    Direction,
    Chapters,
    Comments,
    Settings,
    FontSmaller,
    FontLarger,
    Find,
    Translate,
    Layout,
    ReadAloud,
    Marks,
    Jump,
    Fullscreen,
}
