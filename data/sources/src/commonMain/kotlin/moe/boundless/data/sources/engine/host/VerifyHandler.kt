package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonObject
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.refusalText
import moe.boundless.data.sources.engine.textOrNull

/**
 * `App.requestBrowserVerification({url})`. The address is checked like `executeInWebView`'s, so a source cannot make the
 * app show a page off its allowed hosts: a refused address resolves `{error}` and shows nothing. Otherwise the page is
 * shown and the reply is `undefined` once the reader closes it, or after the verifier's own limit. Never rejects.
 */
internal class VerifyHandler : GuardedHandler() {
    override val channel: String = HostChannels.VERIFY

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val address = payload.textOrNull("url")
        context.services.hostPolicy
            .checkAddress(context.sourceId, address)
            .refusalText
            ?.let { return errorReply(it) }
        context.services.verifier.verify(address.orEmpty())
        return HostReply.Resolve(null)
    }

    override fun failed(): HostReply = errorReply("The page could not be shown.")
}
