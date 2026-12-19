package moe.boundless.core.model.reader

/** Whether the novel reader scrolls or flips fixed pages, and which way a page turn advances. */
public enum class NovelReadingMode {
    Scroll,
    PagedLtr,
    PagedRtl,
    ;

    /** Either paged variant. */
    public val isPaged: Boolean get() = this != Scroll

    /** Only the right to left paged variant. Scroll has no direction. */
    public val isRtl: Boolean get() = this == PagedRtl
}

/**
 * The faces of the novel reader. The first five names predate the bundled fonts and are kept so a saved choice carries over.
 * [family] is the bundled family name the apps register; null means the device's own face.
 */
public enum class NovelFont(
    /** The bundled family, or null for the system face. */
    public val family: String?,
    /** Evens out how big each face looks at one size, measured from the font files. */
    public val sizeScale: Double,
) {
    System(null, 1.0),
    Serif("Novel Literata", 1.0),
    LiterarySerif("Novel EB Garamond", 1.16),
    CrimsonText("Novel Crimson Text", 1.12),
    LibreBaskerville("Novel Libre Baskerville", 0.97),
    AtkinsonHyperlegible("Novel Atkinson Hyperlegible", 1.01),
    Lexend("Novel Lexend", 0.98),
    Nunito("Novel Nunito", 1.03),
    Monospaced("Novel Courier Prime", 1.07),
    DyslexiaFriendly("Novel OpenDyslexic", 0.94),
    ComingSoon("Novel Coming Soon", 0.95),
    PatrickHand("Novel Patrick Hand", 1.05),
    ComicNeue("Novel Comic Neue", 1.02),
    Kalam("Novel Kalam", 0.98),
}

/** The page of the text reader. New values go at the end; an older build reading a newer name falls back to paper. */
public enum class TextBackground(
    /** The page as ARGB. */
    public val background: Int,
    /** The ink as ARGB. */
    public val foreground: Int,
    /** Whether this page can serve as the dark page choice. */
    public val isDark: Boolean,
) {
    Paper(0xFFF5EEDC.toInt(), 0xFF2B2118.toInt(), false),
    White(0xFFFFFFFF.toInt(), 0xFF111111.toInt(), false),
    Sepia(0xFFEDE0C8.toInt(), 0xFF3A2A18.toInt(), false),
    Dark(0xFF1C1C1E.toInt(), 0xFFECECEC.toInt(), true),
    Black(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), true),
    Harbor(0xFFE2E9EF.toInt(), 0xFF1C2A38.toInt(), false),
    Dawn(0xFFF6E3DD.toInt(), 0xFF3B211D.toInt(), false),
    Dusk(0xFF1A2333.toInt(), 0xFFDCE5F2.toInt(), true),
    Mint(0xFFE4F0E6.toInt(), 0xFF1D2B20.toInt(), false),
    Lavender(0xFFEEE9F7.toInt(), 0xFF2B2542.toInt(), false),
    Rose(0xFFF8E7EB.toInt(), 0xFF3C1F28.toInt(), false),
    Gray(0xFFE9E9EC.toInt(), 0xFF1F1F24.toInt(), false),
    Solarized(0xFFFDF6E3.toInt(), 0xFF4F6068.toInt(), false),
    Slate(0xFF2A2F37.toInt(), 0xFFD8DEE8.toInt(), true),
    Forest(0xFF15201A.toInt(), 0xFFCFE3D3.toInt(), true),
    Amber(0xFF1A130E.toInt(), 0xFFE9D3AE.toInt(), true),
    SolarizedDark(0xFF002B36.toInt(), 0xFF9FB0B2.toInt(), true),
    ;

    /** Pages the settings offer. */
    public companion object {
        /** The dark pages, in picker order. */
        public val darkChoices: List<TextBackground> get() = entries.filter { it.isDark }

        /**
         * The five pages the settings list: a reader picks a page, not a palette. [Black] is the AMOLED page. The other pages stay valid:
         * the presets use them and a saved setting, a backup or the Flutter app may hold one, and each still draws.
         */
        public val simpleChoices: List<TextBackground> get() = listOf(Paper, White, Sepia, Dark, Black)

        /** The two pages the Dark Mode Page lists: Dark and the AMOLED one. */
        public val simpleDarkChoices: List<TextBackground> get() = listOf(Dark, Black)
    }
}

/** The colour a new novel highlight is made in. New values go at the end. */
public enum class MarkColor(
    /** The colour as ARGB. */
    public val argb: Int,
) {
    Yellow(0xFFFFD60A.toInt()),
    Green(0xFF34C759.toInt()),
    Blue(0xFF0A84FF.toInt()),
    Pink(0xFFFF2D8F.toInt()),
    Orange(0xFFFF9500.toInt()),
}

/** How a novel highlight is drawn. New values go at the end. */
public enum class MarkStyle {
    Highlighter,
    Underline,
    WavyUnderline,
}
