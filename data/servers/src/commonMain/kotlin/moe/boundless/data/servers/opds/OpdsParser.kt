package moe.boundless.data.servers.opds

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import moe.boundless.data.servers.resolve

/** Reads an OPDS page: 1.2 (Atom XML) or 2.0 (JSON). Addresses in it become absolute against the page's own address. Pure. */
internal object OpdsParser {
    private val json = Json { isLenient = true }
    private const val MAX_SUMMARY = 4000

    /** The page in [body], or null when it is not an OPDS page. */
    fun parse(
        body: String,
        documentUrl: String,
    ): OpdsFeed? {
        val text = body.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return try {
            when {
                text.startsWith("{") -> feedFromJson(text, documentUrl)
                text.startsWith("<") -> feedFromAtom(text, documentUrl)
                else -> null
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** The search address template of an OpenSearch description, or null. */
    fun searchTemplate(
        description: String,
        documentUrl: String,
    ): String? {
        val root = Ksoup.parseXml(description.trimStart('\uFEFF', ' ', '\n', '\r', '\t'), "").children().firstOrNull() ?: return null
        val urls = root.children().filter { local(it.tagName()) == "url" && it.hasAttr("template") }
        val best =
            urls.firstOrNull { "atom" in it.attr("type").lowercase() || "opds" in it.attr("type").lowercase() }
                ?: urls.firstOrNull { it.attr("type").isBlank() || "xml" in it.attr("type").lowercase() }
                ?: return null
        return absolute(documentUrl, best.attr("template"))
    }

    /** [template] with [text] put in: `{searchTerms}`, or the `query` of a `{?query}` template. Other parts are left out. */
    fun expand(
        template: String,
        text: String,
    ): String {
        val encoded = percent(text)
        return Regex("""\{([?&]?)([^}]*)\}""").replace(template) { match ->
            val operator = match.groupValues[1]
            val names = match.groupValues[2].split(',').map { it.trim().trimEnd('?') }
            val wanted = names.filter { it in SEARCH_VARIABLES }
            when {
                wanted.isEmpty() -> ""
                operator.isEmpty() -> encoded
                else -> wanted.withIndex().joinToString("") { (i, name) -> (if (i == 0) operator else "&") + name + "=" + encoded }
            }
        }
    }

    private val SEARCH_VARIABLES = setOf("searchTerms", "query", "q", "term", "terms", "text", "keyword")

    private const val HEX = "0123456789ABCDEF"

    private fun percent(value: String): String =
        buildString {
            for (byte in value.encodeToByteArray()) {
                val code = byte.toInt() and 0xFF
                val char = code.toChar()
                if (code < 0x80 && (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-._~")) {
                    append(char)
                } else {
                    append('%').append(HEX[code shr 4]).append(HEX[code and 0x0F])
                }
            }
        }

    private fun absolute(
        base: String,
        href: String,
    ): String? = href.trim().takeIf { it.isNotEmpty() }?.let { resolve(base, it) }

    // ---- Atom (OPDS 1.2)

    private fun local(name: String): String = name.substringAfter(':').lowercase()

    private fun feedFromAtom(
        text: String,
        documentUrl: String,
    ): OpdsFeed? {
        val root = Ksoup.parseXml(text, "").children().firstOrNull() ?: return null
        if (local(root.tagName()) != "feed") return null
        val links = root.children().filter { local(it.tagName()) == "link" }.mapNotNull { atomLink(it, documentUrl) }
        val entries = root.children().filter { local(it.tagName()) == "entry" }.map { atomEntry(it, documentUrl) }
        return OpdsFeed(
            title = childText(root, "title").orEmpty(),
            entries = entries,
            next = links.firstOrNull { it.has("next") }?.href,
            search = links.firstOrNull { it.has("search") },
        )
    }

    private fun atomEntry(
        element: Element,
        documentUrl: String,
    ): OpdsEntry {
        val links = element.children().filter { local(it.tagName()) == "link" }.mapNotNull { atomLink(it, documentUrl) }
        val author = element.children().firstOrNull { local(it.tagName()) == "author" }?.let { childText(it, "name") }
        val summary = childText(element, "summary") ?: childText(element, "content")
        return OpdsEntry(
            id = childText(element, "id").orEmpty(),
            title = childText(element, "title").orEmpty(),
            author = author,
            summary = summary?.take(MAX_SUMMARY),
            links = links,
        )
    }

    private fun atomLink(
        element: Element,
        documentUrl: String,
    ): OpdsLink? {
        val href = absolute(documentUrl, element.attr("href")) ?: return null
        var count: Int? = null
        for (attribute in element.attributes()) if (local(attribute.key) == "count") count = attribute.value.trim().toIntOrNull()
        return OpdsLink(
            rel = element.attr("rel").trim().ifEmpty { "alternate" },
            type = element.attr("type").trim(),
            href = href,
            title = element.attr("title").trim().ifEmpty { null },
            count = count,
        )
    }

    private fun childText(
        element: Element,
        name: String,
    ): String? =
        element
            .children()
            .firstOrNull { local(it.tagName()) == name }
            ?.text()
            ?.trim()
            ?.ifEmpty { null }

    // ---- JSON (OPDS 2.0)

    private fun feedFromJson(
        text: String,
        documentUrl: String,
    ): OpdsFeed? {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return null
        if ("publications" !in root && "navigation" !in root && "groups" !in root && "metadata" !in root) return null
        val links = (root["links"] as? JsonArray).orEmpty().mapNotNull { jsonLink(it, documentUrl) }
        val entries = ArrayList<OpdsEntry>()
        collect(root, documentUrl, entries)
        for (group in (root["groups"] as? JsonArray).orEmpty()) (group as? JsonObject)?.let { collect(it, documentUrl, entries) }
        return OpdsFeed(
            title = (root["metadata"] as? JsonObject)?.let { text(it["title"]) }.orEmpty(),
            entries = entries,
            next = links.firstOrNull { it.has("next") }?.href,
            search = links.firstOrNull { it.has("search") },
        )
    }

    private fun collect(
        source: JsonObject,
        documentUrl: String,
        out: MutableList<OpdsEntry>,
    ) {
        for (item in (source["navigation"] as? JsonArray).orEmpty()) {
            val obj = item as? JsonObject ?: continue
            val link = jsonLink(obj, documentUrl, defaultRel = "subsection", defaultType = "application/opds+json") ?: continue
            out += OpdsEntry(link.href, link.title.orEmpty(), null, null, listOf(link))
        }
        for (item in (source["publications"] as? JsonArray).orEmpty()) (item as? JsonObject)?.let { out += publication(it, documentUrl) }
    }

    private fun publication(
        obj: JsonObject,
        documentUrl: String,
    ): OpdsEntry {
        val metadata = obj["metadata"] as? JsonObject ?: JsonObject(emptyMap())
        val links = (obj["links"] as? JsonArray).orEmpty().mapNotNull { jsonLink(it, documentUrl) }.toMutableList()
        val images =
            (obj["images"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { image ->
                val href = absolute(documentUrl, text(image["href"]).orEmpty()) ?: return@mapNotNull null
                href to (image["width"] as? JsonPrimitive)?.intOrNull
            }
        // The widest picture is the cover and the narrowest the thumbnail; one picture is both.
        val sorted = images.sortedBy { it.second ?: Int.MAX_VALUE }
        sorted.firstOrNull()?.let { links += OpdsLink(rel = "http://opds-spec.org/image/thumbnail", type = "image/*", href = it.first) }
        sorted.lastOrNull()?.let { links += OpdsLink(rel = "http://opds-spec.org/image", type = "image/*", href = it.first) }
        return OpdsEntry(
            id = text(metadata["identifier"]) ?: links.firstOrNull { it.isAcquisition }?.href.orEmpty(),
            title = text(metadata["title"]).orEmpty(),
            author = names(metadata["author"]).ifEmpty { null },
            summary = (text(metadata["description"]) ?: text(metadata["subtitle"]))?.take(MAX_SUMMARY),
            links = links,
        )
    }

    private fun jsonLink(
        element: JsonElement,
        documentUrl: String,
        defaultRel: String = "alternate",
        defaultType: String = "",
    ): OpdsLink? {
        val obj = element as? JsonObject ?: return null
        val templated = (obj["templated"] as? JsonPrimitive)?.booleanOrNull == true
        val raw = text(obj["href"]) ?: return null
        val href =
            if (templated) {
                val before = raw.substringBefore('{')
                (if (before.isEmpty()) documentUrl.substringBefore('?') else absolute(documentUrl, before))?.plus(raw.substringFrom('{'))
            } else {
                absolute(documentUrl, raw)
            }
        href ?: return null
        val rel =
            when (val value = obj["rel"]) {
                is JsonArray -> value.mapNotNull { text(it) }.joinToString(" ")
                else -> text(value).orEmpty()
            }.ifEmpty { defaultRel }
        val properties = obj["properties"] as? JsonObject
        val count =
            (properties?.get("numberOfItems") as? JsonPrimitive)?.intOrNull ?: (properties?.get("count") as? JsonPrimitive)?.intOrNull
        return OpdsLink(rel, text(obj["type"]).orEmpty().ifEmpty { defaultType }, href, text(obj["title"]), count)
    }

    private fun String.substringFrom(char: Char): String = if (char in this) substring(indexOf(char)) else ""

    private fun text(element: JsonElement?): String? =
        (element as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.ifEmpty { null }

    private fun names(element: JsonElement?): String =
        when (element) {
            is JsonArray -> element.map { names(it) }.filter { it.isNotEmpty() }.joinToString(", ")
            is JsonObject -> text(element["name"]).orEmpty()
            is JsonPrimitive -> text(element).orEmpty()
            else -> ""
        }
}
