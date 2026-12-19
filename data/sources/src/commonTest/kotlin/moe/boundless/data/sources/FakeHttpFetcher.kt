package moe.boundless.data.sources

import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTextResponse

/** Serves canned responses by URL and records which URLs were asked for. */
internal class FakeHttpFetcher(
    private val responses: Map<String, Outcome<HttpTextResponse>>,
) : HttpFetcher {
    val requested = mutableListOf<String>()

    override suspend fun getText(url: String): Outcome<HttpTextResponse> {
        requested += url
        return responses.getValue(url)
    }
}
