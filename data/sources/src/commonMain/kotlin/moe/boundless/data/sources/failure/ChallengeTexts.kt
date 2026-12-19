package moe.boundless.data.sources.failure

/**
 * Finds the sites a source's error text says a security check stood in front of.
 *
 * The engine words its own failures (`docs/design/source-engine.md`, sections 11 and 12) and raises them as `Challenge` into the
 * source's `schedule` call. A source that catches that and throws an error of its own, or joins several ("A; B"), loses the kind
 * but not the words. These are the engine's four sentences, with `<host>` the lower case host without port:
 *
 * - `Could not get past <host>'s Cloudflare check.`
 * - `Still challenged after solving <host>'s check.`
 * - `<host> just failed its Cloudflare check; waiting a moment before trying again rather than ...`
 * - `Could not load <host>.`
 *
 * What comes out is a hint and nothing more. The caller keeps an origin only when the source's host policy allows it
 * (`VideoFailures`), so a source cannot send the viewer to a site of its choosing by writing the sentence.
 */
public object ChallengeTexts {
    private const val HOST = "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+"

    private val patterns =
        listOf(
            Regex("Could not get past ($HOST)['’]s Cloudflare check\\."),
            Regex("Still challenged after solving ($HOST)['’]s check\\."),
            Regex("($HOST) just failed its Cloudflare check;"),
            Regex("Could not load ($HOST)\\."),
        )

    // Names a page or a file, not a site: "Could not load player.js." says nothing about a security check.
    private val fileEndings =
        setOf("js", "json", "php", "html", "htm", "css", "m3u8", "mpd", "txt", "xml", "jpg", "jpeg", "png", "gif", "webp", "vtt", "srt")

    /** The hosts [text] names as behind a security check, lower case, in the order they appear, each once. */
    public fun hostsIn(text: String): List<String> =
        patterns
            .flatMap { pattern -> pattern.findAll(text).map { it.range.first to it.groupValues[1].lowercase() }.toList() }
            .sortedBy { it.first }
            .map { it.second }
            .filter { host -> host.substringAfterLast('.') !in fileEndings }
            .distinct()

    /** [hostsIn] as `https://<host>` origins, for the host policy to check. The engine's texts name no scheme; a check page is https. */
    public fun originsIn(text: String): List<String> = hostsIn(text).map { "https://$it" }
}
