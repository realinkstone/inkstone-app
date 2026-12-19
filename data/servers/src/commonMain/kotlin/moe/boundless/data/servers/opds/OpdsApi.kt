package moe.boundless.data.servers.opds

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.komga.NO_LOGIN
import moe.boundless.data.servers.komga.SERVER_TIMEOUT_MILLIS
import moe.boundless.data.servers.statusFailure

private const val FEED_CAP_BYTES: Long = 16L * 1024 * 1024
private const val ACCEPT = "application/opds+json, application/atom+xml;q=0.9, application/xml;q=0.8, text/xml;q=0.7, */*;q=0.5"
private const val NOT_OPDS = "This address answered, but not like an OPDS catalog. Check the address."

/** An OPDS catalog over one server's transport. The login (none, or Basic) goes only into the request headers of a call. */
internal class OpdsApi(
    private val baseUrl: String,
    private val transport: HttpTransport,
    private val login: suspend () -> ServerLogin?,
) {
    /** The catalog's first page. */
    suspend fun root(): Outcome<OpdsFeed> = feed(baseUrl)

    /** The page at [url], which a catalog gave as a link. */
    suspend fun feed(url: String): Outcome<OpdsFeed> {
        val response =
            when (val answer = fetch(url)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        return OpdsParser.parse(response, url)?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.Parse(NOT_OPDS))
    }

    /** The search address template of the catalog, from its [search] link (a template itself, or an OpenSearch description). */
    suspend fun searchTemplate(search: OpdsLink): Outcome<String?> {
        if ("opensearchdescription" !in search.type.lowercase()) return Outcome.Success(search.href)
        return when (val answer = fetch(search.href)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> Outcome.Success(OpdsParser.searchTemplate(answer.value, search.href))
        }
    }

    private suspend fun fetch(url: String): Outcome<String> {
        val signedIn = login() ?: return Outcome.Failure(AppError.Http(HTTP_UNAUTHORIZED, NO_LOGIN))
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = ACCEPT
        headers["User-Agent"] = "Boundless"
        headers.putAll(signedIn.headers())
        val request =
            TransportRequest(
                method = "GET",
                url = url,
                headers = headers,
                timeoutMillis = SERVER_TIMEOUT_MILLIS,
                repeatable = true,
                maxBodyBytes = FEED_CAP_BYTES,
            )
        return when (val answer = transport.execute(request)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                statusFailure(answer.value)?.let { Outcome.Failure(it) }
                    ?: Outcome.Success(answer.value.body.decodeToString())
            }
        }
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
    }
}
