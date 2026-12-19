package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostReply
import kotlin.io.encoding.Base64

/**
 * `App.descrambleImage({base64, headers})`. Always resolves `{base64}` or `{error}` and never rejects, so a source can
 * fall back to the still scrambled image on `'error' in result`. The decode, the descrambling and the encode of a whole
 * image run on the default dispatcher, off the lane the handlers share.
 */
internal class DescrambleHandler(
    private val dispatchers: DispatcherProvider,
) : GuardedHandler() {
    override val channel: String = HostChannels.DESCRAMBLE

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val text = textOf(payload["base64"]) ?: return errorReply(UNREADABLE)
        val headers = payload.textMapOrEmpty("headers")
        val recipe = textOf(payload["recipe"])
        return withContext(dispatchers.default) {
            val bytes = imageBytesOf(text) ?: return@withContext errorReply(UNREADABLE)
            when (val result = context.services.descrambler.descramble(bytes, headers, recipe)) {
                is Outcome.Success -> HostReply.Resolve(JsonObject(mapOf("base64" to JsonPrimitive(Base64.encode(result.value)))))
                is Outcome.Failure -> errorReply(result.error.message)
            }
        }
    }

    override fun failed(): HostReply = errorReply("The image could not be processed.")

    /** Nothing at all is the empty string, as in the Flutter app. A value that is not text cannot be image bytes. */
    private fun textOf(field: JsonElement?): String? =
        when {
            field == null || field is JsonNull -> ""
            field is JsonPrimitive && field.isString -> field.content
            else -> null
        }

    private companion object {
        const val UNREADABLE = "The image bytes could not be read."
    }
}
