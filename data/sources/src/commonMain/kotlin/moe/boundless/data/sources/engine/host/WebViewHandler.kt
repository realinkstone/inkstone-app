package moe.boundless.data.sources.engine.host

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.flagOrNull
import moe.boundless.data.sources.engine.refusalText
import moe.boundless.data.sources.engine.textOrNull
import moe.boundless.data.sources.webview.WebScriptRequest

/**
 * `App.executeInWebView({html or url, baseUrl, script, timeoutMs, runBeforePageScripts})`. The address checked is `url`
 * when there is one, else `baseUrl`, and a blank, `about:blank` or non http address is refused even for a source that
 * may reach any host. Resolves `{value}` or `{error}`, a refusal included. Never rejects.
 *
 * Queueing, the result cache and the timeout are the script runner's.
 */
internal class WebViewHandler : GuardedHandler() {
    override val channel: String = HostChannels.WEB_VIEW

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val url = payload.textOrNull("url")
        val baseUrl = payload.textOrNull("baseUrl")
        context.services.hostPolicy
            .checkAddress(context.sourceId, url ?: baseUrl)
            .refusalText
            ?.let { return errorReply(it) }
        val request =
            WebScriptRequest(
                html = payload.textOrNull("html"),
                url = url,
                baseUrl = baseUrl.orEmpty(),
                script = payload.textOrNull("script").orEmpty(),
                timeoutMillis = timeoutMillis(payload),
                runBeforePageScripts = payload.flagOrNull("runBeforePageScripts") == true,
                sourceId = context.sourceId,
                allowedHosts = context.services.hostPolicy.allowedHosts(context.sourceId),
            )
        return when (val result = context.services.scripts.run(request)) {
            is ScriptResult.Value -> valueReply(result.json)
            is ScriptResult.Failure -> errorReply(result.message)
        }
    }

    override fun failed(): HostReply = errorReply("The script could not be run.")

    /** The source's own `timeoutMs`, truncated to whole milliseconds. Anything that is not a positive number is the default. */
    private fun timeoutMillis(payload: JsonObject): Long =
        payload["timeoutMs"]
            .numberOrNull()
            ?.takeIf { it.isFinite() }
            ?.toLong()
            ?.takeIf { it > 0 }
            ?: SourceLimits.webViewScript.inWholeMilliseconds

    /** `{value}`, with a null for a script that reported nothing. Text that is not JSON is an error and not a thrown one. */
    private fun valueReply(json: String?): HostReply {
        val value =
            try {
                json?.let { Json.parseToJsonElement(it) }
            } catch (_: SerializationException) {
                return errorReply("The script reported a result that could not be read.")
            }
        return HostReply.Resolve(JsonObject(mapOf("value" to (value ?: JsonNull))))
    }
}
