package moe.boundless.core.model.reader

/**
 * A look for the novel page in one tap: a face, a page and the numbers that go with them, as a bookseller would set a shelf. A preset
 * writes only the fields of appearance it names, never how pages turn, and the reader can still move any slider afterwards.
 */
public enum class NovelPreset(
    public val font: NovelFont,
    public val page: TextBackground,
    /** Percent of the body size. */
    public val fontSize: Double,
    public val lineSpacing: Double,
    public val paragraphSpacing: Double,
    /** Percent of the reading measure. */
    public val margins: Double,
    public val justify: Boolean,
    public val firstLineIndent: Boolean,
) {
    Classic(NovelFont.Serif, TextBackground.Paper, 105.0, 1.35, 14.0, 100.0, false, false),
    Book(NovelFont.LiterarySerif, TextBackground.Sepia, 108.0, 1.3, 6.0, 110.0, true, true),
    Night(NovelFont.System, TextBackground.Black, 100.0, 1.4, 16.0, 100.0, false, false),
    Lamplight(NovelFont.CrimsonText, TextBackground.Amber, 106.0, 1.4, 12.0, 105.0, false, false),
    Focus(NovelFont.Lexend, TextBackground.Mint, 100.0, 1.6, 18.0, 120.0, false, false),
    LargePrint(NovelFont.AtkinsonHyperlegible, TextBackground.White, 130.0, 1.5, 20.0, 100.0, false, false),
    Easy(NovelFont.DyslexiaFriendly, TextBackground.Paper, 110.0, 1.7, 22.0, 110.0, false, false),
    Calm(NovelFont.Nunito, TextBackground.Harbor, 105.0, 1.45, 16.0, 100.0, false, false),
    ;

    /** [settings] with this look written over its appearance. */
    public fun applyTo(settings: NovelReaderSettings): NovelReaderSettings =
        settings.copy(
            font = font,
            textBackground = page,
            fontSize = fontSize,
            lineSpacing = lineSpacing,
            paragraphSpacing = paragraphSpacing,
            margins = margins,
            justify = justify,
            firstLineIndent = firstLineIndent,
        )

    /** Whether [settings] already look like this preset. */
    public fun matches(settings: NovelReaderSettings): Boolean =
        settings.font == font &&
            settings.textBackground == page &&
            settings.fontSize == fontSize &&
            settings.lineSpacing == lineSpacing &&
            settings.paragraphSpacing == paragraphSpacing &&
            settings.margins == margins &&
            settings.justify == justify &&
            settings.firstLineIndent == firstLineIndent
}
