package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef

/**
 * What the app does about a link, once the state it depends on is known (the Flutter `DeepLinkEffects`, as data). The shell
 * performs it: it pops whatever is pushed over the tabs, then does this.
 */
public sealed interface LinkRoute {
    /** Show [tab]. A tab the reader hid has already become Library. */
    public data class SwitchTab(
        val tab: AppTab,
    ) : LinkRoute

    /** Open [tab], the Search tab or the Library when the reader hid it, and look [query] up in every source there. */
    public data class SearchFor(
        val query: String,
        val tab: AppTab,
    ) : LinkRoute

    /** Open the page of [series]. A source that is not installed is that page's own empty state. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : LinkRoute

    /** Open the Sources page with [url] in the add field. The reader taps Add; a link never installs anything. */
    public data class AddRepository(
        val url: String,
    ) : LinkRoute

    /** Open a page of Settings. */
    public data class OpenPage(
        val page: LinkPage,
    ) : LinkRoute

    /**
     * Open the profile of [username]: the reader's own for `boundless://profile` when signed in. [own] says it is the signed in
     * reader's, whose Profile page the apps have; anyone else's is the public page on the website.
     */
    public data class OpenProfile(
        val username: String,
        val own: Boolean = false,
    ) : LinkRoute

    /** Open the comment thread preview [threadId]. */
    public data class OpenThread(
        val threadId: String,
    ) : LinkRoute

    /** Open Community on the Friends segment. */
    public data object OpenFriends : LinkRoute

    /** Resume the last chapter read, or show the Library when there is nothing to resume. The shell asks for the target. */
    public data object ResumeReading : LinkRoute

    /** Hand a tracker's OAuth return to the tracking slice. */
    public data class CompleteTrackerSignIn(
        val callback: AppLink.TrackerCallback,
    ) : LinkRoute

    /** Do nothing but write [logMessage] to the error log as a warning. */
    public data class Ignore(
        val logMessage: String,
    ) : LinkRoute
}

/** Decides what each [AppLink] does, from the reader's layout and who is signed in. Pure. */
public object LinkRouter {
    /**
     * The route for [link]. [layout] turns a link to a hidden tab into Library. [ownUsername] is the signed in reader's username,
     * or null when signed out, and then `boundless://profile` falls back to the More tab, where the account lives, instead of a
     * route that needs a name that does not exist.
     */
    public fun route(
        link: AppLink,
        layout: NavLayout,
        ownUsername: String?,
    ): LinkRoute =
        when (link) {
            is AppLink.OpenTab -> LinkRoute.SwitchTab(ShellTabs.landing(link.tab, layout))
            is AppLink.Search -> LinkRoute.SearchFor(link.query, ShellTabs.landing(AppTab.Search, layout))
            is AppLink.OpenSeries -> LinkRoute.OpenSeries(link.series)
            is AppLink.AddRepository -> LinkRoute.AddRepository(link.url)
            is AppLink.OpenPage -> LinkRoute.OpenPage(link.page)
            AppLink.ContinueReading -> LinkRoute.ResumeReading
            AppLink.OpenFriends -> LinkRoute.OpenFriends
            is AppLink.Profile -> profile(link.username ?: ownUsername, ownUsername)
            is AppLink.CommentThread -> LinkRoute.OpenThread(link.threadId)
            is AppLink.TrackerCallback -> LinkRoute.CompleteTrackerSignIn(link)
            is AppLink.Ignored -> LinkRoute.Ignore(link.logMessage)
        }

    private fun profile(
        username: String?,
        ownUsername: String?,
    ): LinkRoute =
        if (username.isNullOrBlank()) {
            LinkRoute.SwitchTab(AppTab.More)
        } else {
            LinkRoute.OpenProfile(username, own = ownUsername != null && username.equals(ownUsername, ignoreCase = true))
        }
}

/** The website's public pages, which the apps open in a browser. */
public object WebPages {
    private const val SITE = "https://boundless.moe"
    private const val HEX = "0123456789ABCDEF"
    private const val NIBBLE = 4
    private const val LOW = 0x0F
    private const val BYTE = 0xFF

    /** The public page of the profile [username], the name percent encoded as one path segment. */
    public fun profile(username: String): String = "$SITE/u/${segment(username)}"

    // Letters, digits and `-._~` stay; every other byte of the UTF-8 form is escaped, so a slash or a space cannot change the path.
    private fun segment(text: String): String =
        buildString {
            for (byte in text.encodeToByteArray()) {
                val code = byte.toInt() and BYTE
                val char = code.toChar()
                if (code < ASCII && (char.isLetterOrDigit() || char in "-._~")) {
                    append(char)
                } else {
                    append('%')
                    append(HEX[code shr NIBBLE])
                    append(HEX[code and LOW])
                }
            }
        }

    private const val ASCII = 0x80
}
