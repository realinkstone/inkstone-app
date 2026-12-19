package moe.boundless.kmp.settings.appearance

/** The sections of the Appearance page, top to bottom. The name is the stable key of the section's item in the list. */
internal enum class AppearanceSection(
    /** Sections of one shape share composition work. */
    val contentType: String,
) {
    /** The accent swatches and the Dynamic Cover Accent switch. */
    Accent("card"),

    /** The glass colour variants of the launcher icon, right under the accent they go with. */
    AppIcon("card"),

    /** System, Light, Dark or AMOLED. */
    Display("card"),

    /** Normal or Liquid Glass, with the cost note. */
    Theme("card"),

    /** The tab bar looks, each shown as the real bar. */
    NavBar("card"),

    /** Reduce Visual Effects and the Interface Font. */
    Interface("card"),

    /** The rows of the All Sources page, their size, the covers, the source badge and the edge blur. */
    Catalogue("card"),

    /** The frame rate of the app and of each screen: unlocked at the display's top rate, or locked lower. */
    FrameRate("card"),

    /** The pages that belong to Appearance: Library Cards and Card Badges. */
    More("card"),
}
