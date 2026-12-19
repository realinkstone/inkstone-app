package moe.boundless.data.local.format

/** A node of the small tree [Markup] reads: a stretch of [Text] or an [Element]. */
internal sealed interface Node

internal class Text(
    val text: String,
) : Node

/**
 * An element with its name and attribute names lower case and without a namespace prefix (`dc:title` is `title`, `xlink:href` is
 * `href`), so the same lookup finds an attribute whichever way a file spells it.
 */
internal class Element(
    val name: String,
    val attributes: Map<String, String>,
    val children: MutableList<Node> = mutableListOf(),
) : Node {
    fun attribute(name: String): String? = attributes[name.lowercase()]

    /** Every element below this one, in document order, with the name [name]. */
    fun all(name: String): List<Element> {
        val wanted = name.lowercase()
        val found = ArrayList<Element>()

        fun walk(element: Element) {
            for (child in element.children) {
                if (child is Element) {
                    if (child.name == wanted) found += child
                    walk(child)
                }
            }
        }
        walk(this)
        return found
    }

    fun first(name: String): Element? = all(name).firstOrNull()

    /** The first element directly below this one with the name [name]. */
    fun child(name: String): Element? {
        val wanted = name.lowercase()
        return children.firstOrNull { it is Element && it.name == wanted } as Element?
    }

    /** The text of everything below this element, markup removed. */
    val innerText: String
        get() =
            buildString {
                fun walk(element: Element) {
                    for (child in element.children) {
                        when (child) {
                            is Text -> append(child.text)
                            is Element -> if (child.name != "script" && child.name != "style") walk(child)
                        }
                    }
                }
                walk(this@Element)
            }
}

/**
 * A tolerant reader for the markup inside books: the XML of an OPF or a ComicInfo and the XHTML or HTML of a chapter. It does not
 * validate. An end tag closes the nearest open element of its name and an end tag that matches nothing is ignored, void
 * elements and `<tag/>` have no children, comments, doctypes and processing instructions are dropped, `script` and `style` keep
 * their text raw, and entities are decoded.
 */
internal object Markup {
    private const val MAX_DEPTH = 256

    /** The root of [source]: a nameless element holding everything in it. */
    fun parse(source: String): Element {
        val root = Element("#root", emptyMap())
        val open = ArrayList<Element>()
        open += root
        var i = 0
        val text = StringBuilder()

        fun flushText() {
            if (text.isNotEmpty()) {
                open.last().children += Text(Entities.decode(text.toString()))
                text.clear()
            }
        }

        while (i < source.length) {
            val c = source[i]
            if (c != '<') {
                text.append(c)
                i++
                continue
            }
            when {
                source.startsWith("<!--", i) -> {
                    flushText()
                    val end = source.indexOf("-->", i + 4)
                    i = if (end < 0) source.length else end + 3
                }

                source.startsWith("<![CDATA[", i) -> {
                    val end = source.indexOf("]]>", i + 9)
                    val stop = if (end < 0) source.length else end
                    flushText()
                    open.last().children += Text(source.substring(i + 9, stop))
                    i = if (end < 0) source.length else end + 3
                }

                source.startsWith("<!", i) || source.startsWith("<?", i) -> {
                    flushText()
                    val end = source.indexOf('>', i + 2)
                    i = if (end < 0) source.length else end + 1
                }

                source.startsWith("</", i) -> {
                    flushText()
                    val end = source.indexOf('>', i + 2)
                    val stop = if (end < 0) source.length else end
                    val name = localName(source.substring(i + 2, stop).trim())
                    val index = open.indexOfLast { it.name == name }
                    if (index > 0) while (open.size > index) open.removeAt(open.lastIndex)
                    i = if (end < 0) source.length else end + 1
                }

                i + 1 < source.length && (source[i + 1].isLetter() || source[i + 1] == '_') -> {
                    flushText()
                    val tag = readTag(source, i)
                    val element = Element(tag.name, tag.attributes)
                    open.last().children += element
                    i = tag.end
                    if (tag.name in RAW_TEXT && !tag.selfClosing) {
                        val close = source.indexOf("</${tag.name}", i, ignoreCase = true)
                        val stop = if (close < 0) source.length else close
                        if (stop > i) element.children += Text(source.substring(i, stop))
                        val after = if (close < 0) -1 else source.indexOf('>', close)
                        i = if (after < 0) source.length else after + 1
                    } else if (!tag.selfClosing && tag.name !in VOID && open.size < MAX_DEPTH) {
                        // Past the depth cap the element stays a leaf, so a hostile chapter of nested tags cannot overflow the stack.
                        open += element
                    }
                }

                else -> {
                    // A bare "<" that starts no tag is text.
                    text.append(c)
                    i++
                }
            }
        }
        flushText()
        return root
    }

    private class Tag(
        val name: String,
        val attributes: Map<String, String>,
        val selfClosing: Boolean,
        val end: Int,
    )

    private fun readTag(
        source: String,
        start: Int,
    ): Tag {
        var i = start + 1
        val nameStart = i
        while (i < source.length && !source[i].isWhitespace() && source[i] != '>' && source[i] != '/') i++
        val name = localName(source.substring(nameStart, i))
        val attributes = LinkedHashMap<String, String>()
        var selfClosing = false
        while (i < source.length) {
            while (i < source.length && source[i].isWhitespace()) i++
            if (i >= source.length) break
            val c = source[i]
            if (c == '>') {
                i++
                break
            }
            if (c == '/') {
                selfClosing = true
                i++
                continue
            }
            val keyStart = i
            while (i < source.length && !source[i].isWhitespace() && source[i] != '=' && source[i] != '>' && source[i] != '/') i++
            val key = localName(source.substring(keyStart, i))
            while (i < source.length && source[i].isWhitespace()) i++
            var value = ""
            if (i < source.length && source[i] == '=') {
                i++
                while (i < source.length && source[i].isWhitespace()) i++
                if (i < source.length && (source[i] == '"' || source[i] == '\'')) {
                    val quote = source[i]
                    val close = source.indexOf(quote, i + 1)
                    val stop = if (close < 0) source.length else close
                    value = source.substring(i + 1, stop)
                    i = if (close < 0) source.length else close + 1
                } else {
                    val valueStart = i
                    while (i < source.length && !source[i].isWhitespace() && source[i] != '>') i++
                    value = source.substring(valueStart, i)
                }
            }
            if (key.isNotEmpty() && key !in attributes) attributes[key] = Entities.decode(value)
        }
        return Tag(name, attributes, selfClosing, i)
    }

    private fun localName(raw: String): String = raw.substringAfterLast(':').lowercase()

    private val VOID =
        setOf("br", "hr", "img", "meta", "link", "input", "area", "base", "col", "embed", "source", "track", "wbr", "param", "image")
    private val RAW_TEXT = setOf("script", "style")
}

/** The character references books use: the numeric ones and the named ones that turn up in prose. */
internal object Entities {
    fun decode(text: String): String {
        if ('&' !in text) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c != '&') {
                out.append(c)
                i++
                continue
            }
            val semicolon = text.indexOf(';', i + 1)
            if (semicolon < 0 || semicolon - i > MAX_REFERENCE) {
                out.append(c)
                i++
                continue
            }
            val body = text.substring(i + 1, semicolon)
            val replacement = replacementOf(body)
            if (replacement == null) {
                out.append(c)
                i++
            } else {
                out.append(replacement)
                i = semicolon + 1
            }
        }
        return out.toString()
    }

    private fun replacementOf(body: String): String? {
        if (body.startsWith("#")) {
            val code =
                if (body.startsWith("#x") || body.startsWith("#X")) body.drop(2).toIntOrNull(16) else body.drop(1).toIntOrNull()
            return code?.takeIf { it in 1..0x10FFFF && it !in 0xD800..0xDFFF }?.let(::codePoint)
        }
        return NAMED[body]
    }

    private fun codePoint(code: Int): String =
        if (code < 0x10000) {
            code.toChar().toString()
        } else {
            val adjusted = code - 0x10000
            charArrayOf((0xD800 + (adjusted shr 10)).toChar(), (0xDC00 + (adjusted and 0x3FF)).toChar()).concatToString()
        }

    private const val MAX_REFERENCE = 12

    private val NAMED: Map<String, String> =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to " ",
            "copy" to "©",
            "reg" to "®",
            "trade" to "™",
            "hellip" to "…",
            "mdash" to "—",
            "ndash" to "–",
            "lsquo" to "‘",
            "rsquo" to "’",
            "ldquo" to "“",
            "rdquo" to "”",
            "sbquo" to "‚",
            "bdquo" to "„",
            "laquo" to "«",
            "raquo" to "»",
            "bull" to "•",
            "middot" to "·",
            "deg" to "°",
            "times" to "×",
            "divide" to "÷",
            "plusmn" to "±",
            "frac12" to "½",
            "frac14" to "¼",
            "frac34" to "¾",
            "sect" to "§",
            "para" to "¶",
            "euro" to "€",
            "pound" to "£",
            "yen" to "¥",
            "cent" to "¢",
            "iexcl" to "¡",
            "iquest" to "¿",
            "agrave" to "à",
            "aacute" to "á",
            "acirc" to "â",
            "atilde" to "ã",
            "auml" to "ä",
            "aring" to "å",
            "aelig" to "æ",
            "ccedil" to "ç",
            "egrave" to "è",
            "eacute" to "é",
            "ecirc" to "ê",
            "euml" to "ë",
            "igrave" to "ì",
            "iacute" to "í",
            "icirc" to "î",
            "iuml" to "ï",
            "ntilde" to "ñ",
            "ograve" to "ò",
            "oacute" to "ó",
            "ocirc" to "ô",
            "otilde" to "õ",
            "ouml" to "ö",
            "oslash" to "ø",
            "ugrave" to "ù",
            "uacute" to "ú",
            "ucirc" to "û",
            "uuml" to "ü",
            "yacute" to "ý",
            "szlig" to "ß",
            "Agrave" to "À",
            "Aacute" to "Á",
            "Eacute" to "É",
            "Ntilde" to "Ñ",
            "Ouml" to "Ö",
            "Uuml" to "Ü",
            "ensp" to " ",
            "emsp" to " ",
            "thinsp" to " ",
            "zwnj" to "‌",
            "zwj" to "‍",
            "shy" to "­",
            "larr" to "←",
            "rarr" to "→",
            "uarr" to "↑",
            "darr" to "↓",
            "hearts" to "♥",
            "infin" to "∞",
            "ne" to "≠",
            "le" to "≤",
            "ge" to "≥",
        )
}
