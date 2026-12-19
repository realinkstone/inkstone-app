package moe.boundless.desktop.ui.nav

/**
 * The pages that belong to the More hub and have no route in the Android table: Appearance and About are pushed pages here, so the back
 * button, Escape and the settings search treat them like every other page. They sit in their own file so the table of
 * [Route] stays the one the Android app has.
 */
internal sealed interface MoreRoute : Route {
    /** Accent, display, typeface, text size and the pages that belong to Appearance. */
    data object Appearance : MoreRoute

    /** The version, the check for a newer release and where the data lives. */
    data object About : MoreRoute

    /** How the window is drawn: the graphics card or compatibility mode. */
    data object Advanced : MoreRoute

    /** The language of the app's own words. */
    data object Language : MoreRoute
}
