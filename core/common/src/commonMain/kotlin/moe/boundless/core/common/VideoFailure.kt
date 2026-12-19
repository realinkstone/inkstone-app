package moe.boundless.core.common

/** What kind of trouble a video call ran into, for the card the player shows. */
public enum class VideoFailureKind {
    /** The phone could not reach the site: no connection, a failed lookup, a timeout, an error status. */
    Network,

    /** The extension failed in its own code or the site gave it something it could not use. */
    Source,

    /** The app refused on purpose: a host off the extension's allowed list, or restricted content that is locked. */
    Blocked,

    /** A site's security check stands in the way. [VideoFailure.challengeOrigins] lists the sites to verify. */
    Challenge,

    /** The extension, or what was asked of it, is not there any more. */
    NotFound,

    /** The extension has no video. */
    Unsupported,

    /** Anything else, such as the device's secure storage refusing. */
    Other,
}

/**
 * Why `getChapters` or `getVideos` failed, structured so the player can offer the right way out.
 *
 * [message] is a plain sentence safe to show as written. [challengeOrigins] are `https://host` origins the viewer can verify
 * with `SiteVerifier`; every one passed the extension's allowed hosts, so a screen may act on it without checking again, and the
 * list is empty unless [kind] is [VideoFailureKind.Challenge]. [detail] is the engine's own text when [message] says it
 * differently, for a details line or the error log. [host] is the site a [VideoFailureKind.Blocked] or [VideoFailureKind.Network]
 * failure is about, when one is named.
 */
public data class VideoFailure(
    val kind: VideoFailureKind,
    val message: String,
    val challengeOrigins: List<String> = emptyList(),
    val detail: String? = null,
    val host: String? = null,
)
