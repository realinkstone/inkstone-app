package moe.boundless.data.sources.images

import kotlinx.coroutines.CancellationException
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.runtime.ServerAuth
import moe.boundless.data.sources.webview.ChallengeSessionStore

/**
 * The [ImageRequestResolver] over the source layer (ADR 0011). Image loading bypasses the engine's host checks, so the
 * resolver makes the one decision they would have made: whether the reference's source may reach the image's host.
 *
 * Only then do a declared `Authorization`, `Proxy-Authorization` or `Cookie` survive, and only then is the saved session
 * of the image's own origin attached. Without that a source could name a host it may not reach and have the app send the
 * reader's saved login or solved security check there. The `User-Agent` falls back to the device web view's, the order
 * `DefaultSourceHttpClient` uses.
 *
 * The session is read on every request, never kept, so a check solved a second ago applies to the next picture. A picture that
 * names no `User-Agent` goes out with the one its source declared for that image host before (see [ImageAgentMemory]), and only
 * then with the device web view's: a title saved before its source declared an agent, and every History row, keep no headers.
 * It never throws but cancellation.
 */
internal class SourceImageRequestResolver(
    private val hostPolicy: HostPolicy,
    private val sessions: ChallengeSessionStore,
    private val webView: WebViewHostRegistry,
    private val agents: ImageAgentMemory = ImageAgentMemory.None,
    private val liveCookies: LiveCookieReader = LiveCookieReader(webView),
    private val servers: ServerAuth = ServerAuth.None,
) : ImageRequestResolver {
    override suspend fun resolve(ref: ImageRef): ImageRequest {
        // A reader's own server is not an installed source: its login is added here, at fetch time, for its own origin only.
        ref.sourceId?.let { id -> if (ServerSourceIds.isServer(id)) return serverRequest(ref, id) }
        // Fail closed: until the policy has answered, a failure keeps no credential.
        var allowed = false
        return try {
            val url = parseWebUrl(ref.url) ?: return request(ref, emptyMap())
            allowed = mayReach(ref)
            val headers = declaredHeaders(ref.headers)
            val declaredAgent = headers.headerValue(USER_AGENT_HEADER)?.takeIf { it.isNotBlank() }
            if (allowed) {
                attachSession(headers, url.origin)
                attachLiveCookies(headers, ref.url)
            } else {
                headers.dropCredentials()
            }
            if (headers.headerValue(USER_AGENT_HEADER).isNullOrBlank()) {
                headers.setHeader(USER_AGENT_HEADER, rememberedAgent(ref, url.origin, allowed) ?: webView.host.userAgent)
            }
            // What a source declares for a host it may reach is remembered for the pictures that name nothing.
            if (allowed && declaredAgent != null) ref.sourceId?.let { agents.learn(it, url.origin, declaredAgent) }
            request(ref, headers)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            if (allowed) PlainImageRequestResolver.resolve(ref) else request(ref, declaredHeaders(ref.headers).apply { dropCredentials() })
        }
    }

    private suspend fun serverRequest(
        ref: ImageRef,
        sourceId: String,
    ): ImageRequest {
        val headers = LinkedHashMap<String, String>()
        var url = ref.url
        try {
            servers.headersFor(sourceId, ref.url)?.let { headers.putAll(it) }
            if (headers.isNotEmpty()) url = servers.urlFor(sourceId, ref.url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            headers.clear()
            url = ref.url
        }
        if (headers.headerValue(USER_AGENT_HEADER).isNullOrBlank()) headers.setHeader(USER_AGENT_HEADER, webView.host.userAgent)
        return request(ref, headers, url)
    }

    /** The agent the reference's source declared for [origin] earlier, only when the same check allowed the host. */
    private suspend fun rememberedAgent(
        ref: ImageRef,
        origin: String,
        allowed: Boolean,
    ): String? {
        val sourceId = ref.sourceId ?: return null
        return if (allowed) agents.agentFor(sourceId, origin) else null
    }

    private suspend fun mayReach(ref: ImageRef): Boolean {
        val sourceId = ref.sourceId ?: return false
        return hostPolicy.checkAddress(sourceId, ref.url) is AddressAccess.Allowed
    }

    /** The cookies replace any declared `Cookie`, and a non blank agent replaces any declared `User-Agent`. */
    private suspend fun attachSession(
        headers: MutableMap<String, String>,
        origin: String,
    ) {
        val session = sessions.sessionFor(origin) ?: return
        headers.setHeader(COOKIE_HEADER, session.cookieHeader)
        if (session.userAgent.isNotBlank()) headers.setHeader(USER_AGENT_HEADER, session.userAgent)
    }

    /**
     * The cookies the web view holds for the picture's address join the request, over the saved session's of the same name. A site's
     * own script may set one the picture host needs, and a source cannot read it (it is `HttpOnly`), so it is read here, per request,
     * and only for a host the source may reach.
     */
    private suspend fun attachLiveCookies(
        headers: MutableMap<String, String>,
        url: String,
    ) {
        val live = liveCookies.headerFor(url) ?: return
        headers.setHeader(COOKIE_HEADER, mergeCookies(headers.headerValue(COOKIE_HEADER), live))
    }

    private fun request(
        ref: ImageRef,
        headers: Map<String, String>,
        url: String = ref.url,
    ) = ImageRequest(url = url, headers = headers, descramble = ref.scrambled, recipe = ref.recipe, cacheKey = ImageCacheKey.of(ref))
}
