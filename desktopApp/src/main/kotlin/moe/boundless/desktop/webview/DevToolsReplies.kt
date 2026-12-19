package moe.boundless.desktop.webview

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI

/** Reads what the browser answers to the few DevTools calls the host makes, and compares the addresses it is asked about. */
internal object DevToolsReplies {
    private const val MILLIS_PER_SECOND = 1000.0

    /** The text of a string result of `Runtime.evaluate`, or the reason the script could not run. */
    fun evaluation(
        json: String?,
        error: Throwable?,
    ): Evaluation {
        if (error != null || json == null) return Evaluation(null, (error?.cause ?: error)?.message ?: "The page gave no answer.")
        val root = HostJson.parseObject(json) ?: return Evaluation(null, "The page's answer could not be read.")
        val thrown = root["exceptionDetails"]?.runCatching { jsonObject }?.getOrNull()
        if (thrown != null) {
            val description = thrown["exception"]?.runCatching { jsonObject }?.getOrNull()?.let { HostJson.string(it, "description") }
            return Evaluation(null, description ?: HostJson.string(thrown, "text") ?: "The script threw.")
        }
        val value = root["result"]?.runCatching { jsonObject }?.getOrNull()?.get("value") as? JsonPrimitive
        return Evaluation(value?.takeIf { it.isString }?.content)
    }

    /** The cookies of a `Network.getCookies` answer, or null when it is not one. */
    fun cookies(json: String?): List<BrowserCookie>? {
        val list =
            json
                ?.let(HostJson::parseObject)
                ?.get("cookies")
                ?.runCatching { jsonArray }
                ?.getOrNull() ?: return null
        return list.mapNotNull { entry ->
            val cookie = entry.runCatching { jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = HostJson.string(cookie, "name") ?: return@mapNotNull null
            val seconds = cookie["expires"]?.runCatching { jsonPrimitive.doubleOrNull }?.getOrNull()
            BrowserCookie(
                name = name,
                value = HostJson.string(cookie, "value").orEmpty(),
                // The protocol says -1 for a cookie that ends with the session.
                expiresAtEpochMillis = seconds?.takeIf { it > 0 }?.let { (it * MILLIS_PER_SECOND).toLong() },
            )
        }
    }

    /** Whether two addresses name the same page: an empty path is "/", the case of the scheme and host is ignored, a fragment is not read. */
    fun sameAddress(
        a: String,
        b: String,
    ): Boolean = canonical(a) == canonical(b)

    private fun canonical(url: String): String =
        runCatching {
            val uri = URI(url)
            URI(uri.scheme?.lowercase(), uri.authority?.lowercase(), uri.path?.ifEmpty { "/" } ?: "/", uri.query, null).toString()
        }.getOrDefault(url)
}
