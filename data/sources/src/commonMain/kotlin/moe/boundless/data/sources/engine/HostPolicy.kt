package moe.boundless.data.sources.engine

import moe.boundless.core.model.WebUrl
import moe.boundless.core.model.parseWebUrl

/** What the policy decided for one source and host. */
internal enum class HostAccess {
    Allowed,

    /** The source is installed but the host is not on its allowlist. */
    HostNotAllowed,

    /** The source is not installed any more, so nothing it asks for is allowed. */
    SourceNotInstalled,
}

/**
 * Decides which hosts a source may reach. The real implementation reads the installed source fresh on every call, so a
 * reader's change to the allowlist applies on the very next request without reloading the engine.
 *
 * Handlers never call [check] with text they split themselves: they call [checkAddress], which parses the whole address
 * strictly first.
 */
internal fun interface HostPolicy {
    /** [host] comes from a parsed address (see `parseWebUrl`): lower case, no port, no credentials. */
    suspend fun check(
        sourceId: String,
        host: String,
    ): HostAccess

    /**
     * The host patterns [sourceId] may reach, for a page that can leave the address it started on: null for any host,
     * an empty list for none. The default is any host, so only a policy that knows the allowlist narrows it.
     */
    suspend fun allowedHosts(sourceId: String): List<String>? = null
}

/** What checking a whole address found. */
internal sealed interface AddressAccess {
    /** The address is http or https and its host is allowed. Reach it through [url]'s origin. */
    data class Allowed(
        val url: WebUrl,
    ) : AddressAccess

    /** `parseWebUrl` refused the text: another scheme, a malformed host, nothing a browser could read differently. No host to check. */
    data object NotHttp : AddressAccess

    /** A real address whose host is not on the source's allowlist. */
    data class NotAllowed(
        val url: WebUrl,
    ) : AddressAccess

    /** A real address, but the source was removed, so nothing it asks for is allowed. */
    data class NotInstalled(
        val url: WebUrl,
    ) : AddressAccess
}

/**
 * The one host check for an address a script handed over. `schedule`, `executeInWebView` and `requestBrowserVerification`
 * all call it, so the strict parser always runs before the allowlist and no handler splits a host out of text itself.
 * A null [address] is [AddressAccess.NotHttp].
 */
internal suspend fun HostPolicy.checkAddress(
    sourceId: String,
    address: String?,
): AddressAccess {
    val url = address?.let(::parseWebUrl) ?: return AddressAccess.NotHttp
    return when (check(sourceId, url.host)) {
        HostAccess.Allowed -> AddressAccess.Allowed(url)
        HostAccess.HostNotAllowed -> AddressAccess.NotAllowed(url)
        HostAccess.SourceNotInstalled -> AddressAccess.NotInstalled(url)
    }
}

/**
 * The origin a `challenge` rejection may name, or null when the engine must report the failure as `Source` instead.
 * A source writes that rejection itself (`throw {message: 'x', kind: 'challenge', origin: 'https://phish.example'}`) and
 * a screen may act on the origin it reaches: offer to finish the check in a browser, or call `ChallengeSolver.solve`.
 * So an origin counts only when [checkAddress] says [AddressAccess.Allowed] for this source, the same bar as
 * `executeInWebView` and `requestBrowserVerification`. What comes back is the parsed origin, never the script's text, so
 * credentials, a path or a different case in the claim cannot reach the screen.
 */
internal suspend fun HostPolicy.verifiedChallengeOrigin(
    sourceId: String,
    claimedOrigin: String?,
): String? = (checkAddress(sourceId, claimedOrigin) as? AddressAccess.Allowed)?.url?.origin

/** The text a script sees for a host the app refused, the one the Flutter app used. */
internal fun hostNotAllowedMessage(host: String): String = "Host \"$host\" is not on this source's allowed hosts list."

/**
 * The `{error}` text for the channels that never reject, `executeInWebView` and `requestBrowserVerification`, or null
 * for an allowed address. An address with no host reads `Host ""`, and a source that was removed reads like a host that
 * is not allowed, as in the Flutter app.
 */
internal val AddressAccess.refusalText: String?
    get() =
        when (this) {
            is AddressAccess.Allowed -> null
            AddressAccess.NotHttp -> hostNotAllowedMessage("")
            is AddressAccess.NotAllowed -> hostNotAllowedMessage(url.host)
            is AddressAccess.NotInstalled -> hostNotAllowedMessage(url.host)
        }
