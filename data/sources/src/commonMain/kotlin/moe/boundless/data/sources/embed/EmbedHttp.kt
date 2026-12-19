package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.WebUrl
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.hostNotAllowedMessage
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import moe.boundless.data.sources.webview.challenge.challengedPageAddress

/**
 * The only way a resolver reaches the network: the source's own [SourceHttpClient], so cookies, the browser identity and the
 * security check handling apply, after the host policy has allowed the address. A request made while the viewer waits carries
 * the viewer mark, as every request inside `getVideos` does. A check that stops a request is noted in [pages], so the Verify button
 * of the failure opens the page that was challenged.
 */
internal class EmbedHttp(
    private val sourceId: String,
    private val client: SourceHttpClient,
    private val hostPolicy: HostPolicy,
    private val pages: ChallengedPages? = null,
) {
    /** The reply to a GET of [url], whatever its status. */
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Outcome<SourceResponse> =
        when (val access = hostPolicy.checkAddress(sourceId, url)) {
            is AddressAccess.Allowed -> sent(SourceRequest("GET", url, headers), access.url)
            AddressAccess.NotHttp -> Outcome.Failure(AppError.Blocked("Only http and https addresses can be requested."))
            is AddressAccess.NotAllowed -> Outcome.Failure(AppError.Blocked(hostNotAllowedMessage(access.url.host)))
            is AddressAccess.NotInstalled -> Outcome.Failure(AppError.NotFound("$sourceId is no longer available."))
        }

    // A check is reported for the origin the policy allowed, never for text the client built.
    private suspend fun sent(
        request: SourceRequest,
        site: WebUrl,
    ): Outcome<SourceResponse> {
        val reply = client.send(request)
        val error = (reply as? Outcome.Failure)?.error
        if (error !is AppError.Challenge) return reply
        pages?.note(sourceId, site.origin, challengedPageAddress(request.url, site))
        return Outcome.Failure(AppError.Challenge(site.origin, error.message))
    }

    /** The body of a GET of [url] when it answered 2xx. [what] names the page in the failure of any other status. */
    suspend fun text(
        url: String,
        what: String,
        headers: Map<String, String> = emptyMap(),
    ): Outcome<String> =
        when (val reply = get(url, headers)) {
            is Outcome.Failure -> {
                reply
            }

            is Outcome.Success -> {
                if (reply.value.isSuccess) {
                    Outcome.Success(reply.value.body)
                } else {
                    Outcome.Failure(AppError.Http(reply.value.status, "$what answered HTTP ${reply.value.status}."))
                }
            }
        }
}
