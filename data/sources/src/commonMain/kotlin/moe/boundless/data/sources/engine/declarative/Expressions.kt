package moe.boundless.data.sources.engine.declarative

import com.fleeksoft.ksoup.nodes.Element
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

/** What an expression reads from: an element of a page of HTML, or a value of a JSON answer. */
internal sealed interface Node {
    class Html(
        val element: Element,
    ) : Node

    class Json(
        val value: JsonElement,
    ) : Node
}

/**
 * The little language a source file reads the parts of a title with.
 *
 *     selector@attribute | transform | transform  ||  another way to read the same part
 *
 * For HTML, `selector` is a CSS selector (empty means the element itself) and `attribute` is `text`, `html`, `ownText` or the name of an
 * attribute, `text` when it is left out. For JSON, the part before `@` is a path from the node: `data.title`, `chapters[0].name`,
 * `$.items` from the root, and `@` and the attribute are not used. `||` tries the next way when the first found nothing. A transform
 * is `trim`, `lower`, `absolute` (made an address against the page's), `number` (the first number in the text), `iso` (an ISO 8601 date as
 * milliseconds since 1970), `regex:PATTERN` (its first group, or all of it), `replace:FROM=>TO`, `prefix:TEXT` or `suffix:TEXT`. Every way
 * finds a list of texts, empty when nothing matched; a part that is one text takes the first.
 */
internal object Expressions {
    private const val OR = " || "
    private const val PIPE = " | "

    /** Every text [expression] finds in [node]. [pageUrl] is what `absolute` resolves against. */
    fun values(
        expression: String,
        node: Node,
        pageUrl: String,
    ): List<String> {
        for (alternative in expression.split(OR)) {
            val parts = alternative.split(PIPE)
            val found = read(parts.first().trim(), node).map { it.trim() }.filter { it.isNotEmpty() }
            val transformed = parts.drop(1).fold(found) { values, transform -> values.mapNotNull { apply(transform.trim(), it, pageUrl) } }
            val kept = transformed.filter { it.isNotEmpty() }
            if (kept.isNotEmpty()) return kept
        }
        return emptyList()
    }

    /** The first text [expression] finds, or null. */
    fun first(
        expression: String,
        node: Node,
        pageUrl: String,
    ): String? = values(expression, node, pageUrl).firstOrNull()

    /** The nodes [selector] picks in [root]: elements for HTML, the entries of an array (or the one value) for JSON. */
    fun items(
        selector: String,
        root: Node,
    ): List<Node> =
        when (root) {
            is Node.Html -> {
                root.element.select(selector).map { Node.Html(it) }
            }

            is Node.Json -> {
                when (val found = path(selector, root.value)) {
                    is JsonArray -> found.map { Node.Json(it) }
                    null, is JsonNull -> emptyList()
                    else -> listOf(Node.Json(found))
                }
            }
        }

    private fun read(
        expression: String,
        node: Node,
    ): List<String> =
        when (node) {
            is Node.Html -> readHtml(expression, node.element)
            is Node.Json -> readJson(expression, node.value)
        }

    private fun readHtml(
        expression: String,
        element: Element,
    ): List<String> {
        val at = expression.lastIndexOf('@')
        val selector = (if (at >= 0) expression.substring(0, at) else expression).trim()
        val attribute = (if (at >= 0) expression.substring(at + 1) else "text").trim().ifEmpty { "text" }
        val targets = if (selector.isEmpty()) listOf(element) else element.select(selector).toList()
        return targets.map {
            when (attribute) {
                "text" -> it.text()
                "html" -> it.html()
                "ownText" -> it.ownText()
                else -> it.attr(attribute)
            }
        }
    }

    private fun readJson(
        expression: String,
        value: JsonElement,
    ): List<String> =
        when (val found = path(expression, value)) {
            null, is JsonNull -> emptyList()
            is JsonArray -> found.mapNotNull { text(it) }
            else -> listOfNotNull(text(found))
        }

    private fun text(value: JsonElement): String? =
        when (value) {
            is JsonPrimitive -> if (value is JsonNull) null else value.content
            else -> null
        }

    /** `a.b[0].c` from [from]; a leading `$` is the root and an empty path is the value itself. */
    private fun path(
        path: String,
        from: JsonElement,
    ): JsonElement? {
        var current: JsonElement? = from
        val clean = path.trim().removePrefix("$").removePrefix(".")
        if (clean.isEmpty()) return current
        for (step in clean.split('.')) {
            if (step.isEmpty()) continue
            val name = step.substringBefore('[')
            if (name.isNotEmpty()) current = (current as? JsonObject)?.get(name)
            var rest = step.substringAfter('[', "")
            while (rest.isNotEmpty() && current != null) {
                val index = rest.substringBefore(']').toIntOrNull() ?: return null
                current = (current as? JsonArray)?.getOrNull(index)
                rest = rest.substringAfter(']', "").removePrefix("[")
            }
            if (current == null) return null
        }
        return current
    }

    private fun apply(
        transform: String,
        value: String,
        pageUrl: String,
    ): String? {
        val name = transform.substringBefore(':')
        val argument = if (transform.contains(':')) transform.substringAfter(':') else ""
        return when (name) {
            "trim" -> {
                value.trim()
            }

            "lower" -> {
                value.lowercase()
            }

            "absolute" -> {
                absolute(value, pageUrl)
            }

            "number" -> {
                NUMBER.find(value)?.value
            }

            "iso" -> {
                runCatching { Instant.parse(value.trim()).toEpochMilliseconds().toString() }.getOrNull()
            }

            "regex" -> {
                regexFirst(argument, value)
            }

            "replace" -> {
                if (argument.contains("=>")) value.replace(argument.substringBefore("=>"), argument.substringAfter("=>")) else value
            }

            "prefix" -> {
                argument + value
            }

            "suffix" -> {
                value + argument
            }

            else -> {
                value
            }
        }
    }

    private val NUMBER = Regex("""\d+(?:\.\d+)?""")

    /** The most of a text a `regex:` transform reads, and the longest it may take: a pattern from a repository can backtrack for ever. */
    internal const val REGEX_MAX_INPUT = 64 * 1024
    internal val REGEX_BUDGET = 2.seconds

    /** The first group (else the whole match) of [pattern] in the start of [value], or null when it matches nothing or runs out of time. */
    internal fun regexFirst(
        pattern: String,
        value: String,
        budget: Duration = REGEX_BUDGET,
    ): String? {
        val deadline = TimeSource.Monotonic.markNow() + budget
        return try {
            val match = Regex(pattern).find(GuardedText(value.take(REGEX_MAX_INPUT)) { deadline.hasPassedNow() }) ?: return null
            if (match.groupValues.size > 1) match.groupValues[1] else match.value
        } catch (_: RegexTimedOut) {
            null
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Throwable,
        ) {
            // A pattern that does not compile, or one that overflows the stack, reads as no match, as a transform that found nothing.
            null
        }
    }

    private class RegexTimedOut : RuntimeException()

    // The text a pattern reads: every so many reads it asks the clock and gives up once the budget is spent.
    private class GuardedText(
        private val text: String,
        private val expired: () -> Boolean,
    ) : CharSequence {
        private var reads = 0

        override val length: Int get() = text.length

        override fun get(index: Int): Char {
            if ((++reads and CLOCK_MASK) == 0 && expired()) throw RegexTimedOut()
            return text[index]
        }

        override fun subSequence(
            startIndex: Int,
            endIndex: Int,
        ): CharSequence = text.subSequence(startIndex, endIndex)

        override fun toString(): String = text
    }

    private const val CLOCK_MASK = 0x3FF

    /** [value] as a full address, resolved against [pageUrl]; an address that is already full stays as it is. */
    fun absolute(
        value: String,
        pageUrl: String,
    ): String {
        val text = value.trim()
        if (text.isEmpty() || text.startsWith("http://") || text.startsWith("https://") || text.startsWith("data:")) return text
        val scheme = pageUrl.substringBefore("://", "https")
        val rest = pageUrl.substringAfter("://", pageUrl)
        val host = rest.substringBefore('/')
        return when {
            text.startsWith("//") -> {
                "$scheme:$text"
            }

            text.startsWith("/") -> {
                "$scheme://$host$text"
            }

            text.startsWith("?") -> {
                pageUrl.substringBefore('?').substringBefore('#') + text
            }

            else -> {
                val directory = rest.substringBefore('?').substringBefore('#').substringBeforeLast('/', host)
                "$scheme://$directory/$text"
            }
        }
    }
}

/** The `{name}` places of a request template, filled in. A value is made safe for an address only where the template says `{name:url}`. */
internal object Templates {
    fun fill(
        template: String,
        values: Map<String, String>,
    ): String {
        return PLACEHOLDER.replace(template) { match ->
            val name = match.groupValues[1]
            val value = values[name] ?: return@replace match.value
            if (match.groupValues[2].isEmpty()) value else encode(value)
        }
    }

    private fun encode(value: String): String {
        val keep = "-._~"
        val builder = StringBuilder()
        for (byte in value.encodeToByteArray()) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (c < 0x80 && (ch.isLetterOrDigit() || ch in keep)) {
                builder.append(ch)
            } else {
                builder.append('%').append(HEX[c shr 4]).append(HEX[c and 0xF])
            }
        }
        return builder.toString()
    }

    private const val HEX = "0123456789ABCDEF"

    // Only {name} and {name:url}; a value is never scanned again.
    private val PLACEHOLDER = Regex("""\{([^{}:]+)(:url)?\}""")
}
