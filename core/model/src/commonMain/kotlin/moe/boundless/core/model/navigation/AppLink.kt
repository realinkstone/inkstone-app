package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef

/** A screen a link opens that is not a tab or a title: the pages of Settings the widgets and notifications point at. */
public enum class LinkPage(
    /** The host of the `boundless://` link that opens it. */
    public val linkName: String,
) {
    /** The Recent Updates feed (`boundless://updates`). */
    RecentUpdates("updates"),

    /** Settings, Downloads (`boundless://downloads`). */
    Downloads("downloads"),

    /** Settings, Statistics (`boundless://stats`). */
    Statistics("stats"),

    /** The Upcoming releases (`boundless://upcoming`). */
    Upcoming("upcoming"),
}

/**
 * What a link into the app means, apart from what the app does about it (the Flutter `handleDeepLink`, parsed). Every shape
 * the Flutter app accepts is here, and one case holds the rest. [AppLinkParser] makes them, [LinkRouter] decides what each
 * does in the app.
 */
public sealed interface AppLink {
    /** `boundless://library`, `browse`, `search` and `history`: switch to that tab. */
    public data class OpenTab(
        val tab: AppTab,
    ) : AppLink

    /** `boundless://search?q=TITLE`: open the Search tab and look the title up in every source. */
    public data class Search(
        val query: String,
    ) : AppLink

    /**
     * `boundless://series?ext=SOURCE&manga=ID` and `boundless://manga/SOURCE/ID`, the shape the old React Native app shares
     * titles in: open that title's page.
     */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : AppLink

    /**
     * `boundless://addrepo?url=ADDRESS` and the hyphenated `add-repo` of the first Swift app, which third party repository
     * sites still link to. Opens the Sources page with the address filled in. It never adds anything: the reader taps Add.
     */
    public data class AddRepository(
        val url: String,
    ) : AppLink

    /** `boundless://updates`, `downloads` and `stats`. */
    public data class OpenPage(
        val page: LinkPage,
    ) : AppLink

    /** `boundless://friends`: Community on its Friends segment. A new title share pushes this link. */
    public data object OpenFriends : AppLink

    /** `boundless://continue`: resume the last chapter read, like the Continue Reading button. */
    public data object ContinueReading : AppLink

    /**
     * `boundless://profile` (the reader's own, [username] null) and `https://boundless.moe/u/NAME` (a public profile, the path
     * the website's association files list).
     */
    public data class Profile(
        val username: String?,
    ) : AppLink

    /** `https://boundless.moe/series/THREAD`, the other path the website's association files list: a comment thread preview. */
    public data class CommentThread(
        val threadId: String,
    ) : AppLink

    /**
     * `boundless://auth/TRACKER?code=...`, the return of a tracker's OAuth round trip. Only the tracking slice acts on it, and
     * only for a [tracker] it knows, so the sign in of one tracker is never completed with the code of another.
     */
    public data class TrackerCallback(
        val tracker: String,
        val code: String?,
        val error: String?,
        val state: String?,
        val issuer: String?,
    ) : AppLink

    /** Anything else: another scheme, an unknown or incomplete shape. The caller logs [logMessage] and does nothing more. */
    public data class Ignored(
        val raw: String,
    ) : AppLink {
        /** The warning for the error log, in the words of the Flutter app. */
        public val logMessage: String get() = "Ignored an unrecognized boundless:// link: $raw"
    }
}
