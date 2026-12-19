package moe.boundless.data.sources.fakes

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse

/** A [SourceHttpClient] with no network: records requests and answers with [handler]. The default answers 200 with no body. */
internal class FakeSourceHttpClient(
    private val handler: suspend (SourceRequest) -> Outcome<SourceResponse> = { ok("") },
) : SourceHttpClient {
    val requests = mutableListOf<SourceRequest>()
    var invalidations = 0
        private set

    override suspend fun send(request: SourceRequest): Outcome<SourceResponse> {
        requests += request
        return handler(request)
    }

    override fun invalidateAll() {
        invalidations++
    }

    companion object {
        fun ok(
            body: String,
            status: Int = 200,
            headers: Map<String, String> = emptyMap(),
        ): Outcome<SourceResponse> = Outcome.Success(SourceResponse(status, headers, body))

        fun unreachable(message: String = "Could not reach the site."): Outcome<SourceResponse> = Outcome.Failure(AppError.Network(message))
    }
}
