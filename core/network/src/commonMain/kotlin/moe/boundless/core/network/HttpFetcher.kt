package moe.boundless.core.network

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/** A completed HTTP response whose body was read as text. Any status is a response, not a failure. */
public data class HttpTextResponse(
    val status: Int,
    val body: String,
)

/**
 * The one way the data layer reads a URL. Failing to get any response is an [Outcome.Failure]; a response with an
 * error status is still a success here, because only the caller knows what that status means.
 */
public interface HttpFetcher {
    public suspend fun getText(url: String): Outcome<HttpTextResponse>

    /**
     * [getText] that fails with a network error when the body is longer than [maxBytes]. The default reads the whole body
     * and then checks it; [KtorHttpFetcher] stops reading at the cap.
     */
    public suspend fun getText(
        url: String,
        maxBytes: Long,
    ): Outcome<HttpTextResponse> =
        when (val fetched = getText(url)) {
            is Outcome.Failure -> {
                fetched
            }

            is Outcome.Success -> {
                if (fetched.value.body.length > maxBytes) {
                    Outcome.Failure(AppError.Network(TOO_LARGE))
                } else {
                    fetched
                }
            }
        }

    public companion object {
        /** What a body past its cap is reported as. */
        public const val TOO_LARGE: String = "The response is too large."
    }
}
