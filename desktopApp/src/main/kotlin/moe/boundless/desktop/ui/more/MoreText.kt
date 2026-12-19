package moe.boundless.desktop.ui.more

import moe.boundless.desktop.ui.common.BlurHold
import moe.boundless.desktop.ui.common.BlurPreference
import moe.boundless.desktop.ui.common.Tr

/** The words of the More hub, the Settings search and the Appearance page. The sentences that depend on a number are functions. */
internal object MoreText {
    const val TITLE = "More"
    const val SEARCH_HINT = "Search settings (Ctrl+K)"
    const val SEARCH_SHORT = "Search settings"

    // The Search Settings page.
    const val SEARCH_PAGE = "Search Settings"
    const val SEARCH_CLEAR = "Clear search"
    const val SEARCH_PROMPT_TITLE = "Search across every setting"
    const val SEARCH_PROMPT_BODY = "Type a name like \"accent\" or \"reading hours\" to jump straight to it."
    const val SEARCH_NONE_TITLE = "No matching settings"

    fun searchNone(query: String): String = "Nothing found for \"$query\"."

    fun searchCount(count: Int): String = if (count == 1) "1 setting" else "$count settings"

    fun searchResult(
        label: String,
        section: String,
    ): String = "$label, $section"

    // The groups of the hub, in the order of the Android hub.
    const val GROUP_APPEARANCE = "Appearance"
    const val GROUP_LIBRARY = "Library"
    const val GROUP_READING = "Reading"
    const val GROUP_SYNC = "Sync"
    const val GROUP_CONTENT_FAMILY = "Content & Family"
    const val GROUP_PRIVACY = "Privacy"
    const val GROUP_NOTIFICATIONS = "Notifications"
    const val GROUP_EXTENSIONS = "Extensions"
    const val GROUP_NETWORK = "Network"
    val GROUP_DISCORD: String get() = Tr.t("Discord")
    const val GROUP_SUPPORT = "Support"
    const val GROUP_ABOUT = "About"
    const val GROUP_MODERATION = "Moderation"
    val DIAGNOSTICS_COPIED: String get() = Tr.t("Diagnostics copied. Paste them into your message to support.")
    val DIAGNOSTICS_MISSING: String get() = Tr.t("The diagnostics are not available in this run.")
    const val ABOUT_NOTE =
        "Reader is for content you bring yourself. Reading never needs an account; signing in adds sync, comments and profiles."
    val MAIL_FAILED: String get() = Tr.t("No mail program answered. The address support@boundless.moe is on the clipboard.")
    val LINK_FAILED: String get() = Tr.t("The page could not be opened in a browser.")
    const val OPENS_IN_BROWSER = "Opens in your browser"

    // The Discord group, in the words of the Mac.
    val DISCORD_ACTIVITY: String get() = Tr.t("Show Reading Activity")
    const val DISCORD_ACTIVITY_NOTE =
        "Shows what you're reading, its cover, and a Read on Boundless link on your Discord profile. Needs the Discord desktop app open."

    // The profile card at the top of the hub.
    const val PROFILE = "Profile"
    const val PROFILE_SIGN_IN = "Sign in to Boundless"
    const val PROFILE_SIGN_IN_NOTE = "Get a profile, comment and sync your library."

    fun profileHandle(username: String): String = "@$username"

    fun profileLevel(level: Int): String = "Level $level"

    const val PROFILE_VERIFIED = "Verified"
}

/** The words of the Appearance page. */
internal object AppearanceText {
    const val TITLE = "Appearance"
    const val DISPLAY = "Display"
    val INTERFACE: String get() = Tr.t("Interface")
    const val MORE = "More"

    const val REDUCE_EFFECTS = "Reduce Visual Effects"
    const val REDUCE_EFFECTS_ON = "On. The ambient background and extra effects are held off."
    const val REDUCE_EFFECTS_OFF = "Off. Effects run as you set them."

    val BLUR: String get() = Tr.t("Progressive Blur")
    val BLUR_ON: String get() = Tr.t("On")
    val BLUR_PAINTED: String get() = Tr.t("Painted fade only")
    const val BLUR_ON_NOTE = "Content blurs more the nearer it gets to an edge, and dissolves into the page instead of being cut."
    const val BLUR_PAINTED_NOTE = "A plain painted fade at the edges. It costs the least."
    const val BLUR_HELD_REDUCED = "On, but held off while Reduce Visual Effects or Windows animations are off. The painted fade is used."
    const val BLUR_HELD_PROCESSOR = "On, but held off in compatibility mode, which draws with the processor. The painted fade is used."
    const val BLUR_HELD_SLOW = "On, but this PC drew the blur slowly, so the painted fade is used. The blur is tried again next start."
    const val BLUR_HELD_UNSUPPORTED = "On, but this PC cannot draw the blur. The painted fade is used."

    /** The note under the Progressive Blur row: what the choice does, or what holds it off. Pure, so a test pins every sentence. */
    fun blurNote(
        preference: BlurPreference,
        hold: BlurHold,
    ): String =
        when {
            preference == BlurPreference.Painted -> BLUR_PAINTED_NOTE
            hold == BlurHold.ReducedEffects -> BLUR_HELD_REDUCED
            hold == BlurHold.Processor -> BLUR_HELD_PROCESSOR
            hold == BlurHold.TooSlow -> BLUR_HELD_SLOW
            hold == BlurHold.Unsupported -> BLUR_HELD_UNSUPPORTED
            else -> BLUR_ON_NOTE
        }

    const val TEXT_SIZE = "Interface Text Size"
    const val TEXT_SIZE_NOTE = "Makes the words of the app larger or smaller."

    val BROWSE_LAYOUT: String get() = Tr.t("Browse Layout")
    val LAYOUT_LIST: String get() = Tr.t("List")
    val LAYOUT_TOP_BAR: String get() = Tr.t("Top Bar")
    val LAYOUT_LIST_NOTE: String get() = Tr.t("Every feed of a source at once, each a row of covers.")
    val LAYOUT_TOP_BAR_NOTE: String get() = Tr.t("One grid, with a row of pills to switch between feeds.")
    const val ALL_SOURCES = "All Sources in Browse"
    const val ALL_SOURCES_NOTE = "One page that merges every source."
    const val BROWSE_START = "Open Browse On"
    const val BROWSE_START_NOTE = "All Sources or the list of sources."
    const val START_AUTOMATIC = "Automatic"
    const val START_ALL_SOURCES = "All Sources"
    const val START_SOURCES = "Sources"

    const val MODE_SYSTEM = "System"
    const val MODE_LIGHT = "Light"
    const val MODE_DARK = "Dark"
    const val MODE_AMOLED = "AMOLED"

    const val GLASS_HELD_OFF =
        "Surfaces are drawn flat for now because of Reduce Visual Effects, the battery saver or the transparency setting of Windows."
    const val NOT_ON_WINDOWS =
        "App Icon and Frame rate are phone settings. The launch animation, the cover fly animation and the Dynamic Cover Accent " +
            "are not drawn by the Windows app yet."

    // The pages that belong to Appearance.
    val SERIES_PAGE: String get() = Tr.t("Series Page")
    val SERIES_PAGE_NOTE: String get() = Tr.t("Synopsis, chapter list and which page a series opens on.")
    val LIBRARY_CARDS: String get() = Tr.t("Library Cards")
    val LIBRARY_CARDS_NOTE: String get() = Tr.t("Compact grid, detailed list, grid size and reading progress.")
    val CARD_BADGES: String get() = Tr.t("Card Badges")
    val CARD_BADGES_NOTE: String get() = Tr.t("Which badges covers carry and which corner each one sits in.")

    fun percent(scale: Int): String = "$scale%"
}
