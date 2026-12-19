package moe.boundless.data.local.format

/** The pictures one spine document shows, in the order they come, and how many came before each wanted id. */
internal class DocPictures(
    val pictures: List<String>,
    val idOffsets: Map<String, Int>,
)

/**
 * A style rule that paints a picture: the simple selector it ends in (`tag`, `.class`, `#id` or a mix) and the picture it paints, as a
 * path in the archive. Where a selector has several parts only the last one is kept, so a rule may match a little more than the CSS says.
 */
internal class CssRule(
    private val tag: String?,
    private val id: String?,
    private val classes: Set<String>,
    val picture: String,
) {
    fun matches(element: Element): Boolean {
        if (tag != null && element.name != tag) return false
        if (id != null && element.attribute("id") != id) return false
        if (classes.isEmpty()) return true
        val have = element.attribute("class")?.split(WHITE_SPACE).orEmpty()
        return classes.all { it in have }
    }

    private companion object {
        val WHITE_SPACE = Regex("""\s+""")
    }
}

/** A small reader of the style sheets inside books, for one thing only: which rules paint a background picture. */
internal object Css {
    private val COMMENT = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val BACKGROUND = Regex("""(?i)\bbackground(?:-image)?\s*:([^;}]*)""")
    private val URL = Regex("""(?i)url\(\s*(?:"([^"]*)"|'([^']*)'|([^)\s]*))\s*\)""")
    private val COMBINATOR = Regex("""[\s>+~]+""")
    private val COMPOUND = Regex("""^([a-zA-Z][\w-]*|\*)?((?:[.#][\w-]+)*)$""")
    private val PART = Regex("""([.#])([\w-]+)""")

    /** The first picture a block of declarations (a style attribute, or the inside of a rule) paints as a background, as written. */
    fun backgroundOf(declarations: String): String? {
        for (match in BACKGROUND.findAll(declarations)) {
            val url = URL.find(match.groupValues[1]) ?: continue
            return url.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: continue
        }
        return null
    }

    /** The rules of [source] that paint a background picture, [pictureAt] turning each address into a path in the archive or null. */
    fun rules(
        source: String,
        pictureAt: (String) -> String?,
    ): List<CssRule> {
        val out = ArrayList<CssRule>()
        read(COMMENT.replace(source, ""), pictureAt, out)
        return out
    }

    private fun read(
        text: String,
        pictureAt: (String) -> String?,
        out: MutableList<CssRule>,
    ) {
        var start = 0
        while (start < text.length) {
            val open = text.indexOf('{', start)
            if (open < 0) return
            val close = closing(text, open)
            val head = text.substring(start, open).substringAfterLast(';').trim()
            val inner = text.substring(open + 1, close)
            if (head.startsWith("@")) {
                if (head.startsWith("@media") || head.startsWith("@supports")) read(inner, pictureAt, out)
            } else {
                val picture = backgroundOf(inner)?.let(pictureAt)
                if (picture != null) {
                    for (selector in head.split(',')) selectorRule(selector, picture)?.let { out.add(it) }
                }
            }
            start = close + 1
        }
    }

    // The index of the brace that closes the one at [open], or the last index when the text ends first.
    private fun closing(
        text: String,
        open: Int,
    ): Int {
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
        }
        return text.length - 1
    }

    // Pseudo elements and classes, attribute tests and the bare `*` are left out: they are not what paints a page.
    private fun selectorRule(
        raw: String,
        picture: String,
    ): CssRule? {
        val last = raw.trim().split(COMBINATOR).lastOrNull { it.isNotEmpty() } ?: return null
        val match = COMPOUND.matchEntire(last) ?: return null
        val tag = match.groupValues[1].lowercase().takeIf { it.isNotEmpty() && it != "*" }
        var id: String? = null
        val classes = HashSet<String>()
        for (part in PART.findAll(match.groupValues[2])) {
            if (part.groupValues[1] == "#") id = part.groupValues[2] else classes += part.groupValues[2]
        }
        if (tag == null && id == null && classes.isEmpty()) return null
        return CssRule(tag, id, classes, picture)
    }
}

internal object EpubPictureScan {
    /**
     * The pictures [root] shows in document order: an `img`, an SVG `image`, and an element painted with a background picture by its
     * style attribute or one of [rules]. An element has the one background, the last that names a picture. [pictureAt] turns an
     * address in the document into a path in the archive, or null when it is not a raster picture there. [wanted] are the ids whose
     * place among the pictures is wanted.
     */
    fun scan(
        root: Element,
        wanted: Set<String>,
        rules: List<CssRule>,
        pictureAt: (String) -> String?,
    ): DocPictures {
        val found = ArrayList<String>()
        val offsets = HashMap<String, Int>()

        fun visit(element: Element) {
            element.attribute("id")?.let { if (it in wanted && it !in offsets) offsets[it] = found.size }
            val background =
                element.attribute("style")?.let { style -> Css.backgroundOf(style)?.let(pictureAt) }
                    ?: rules.lastOrNull { it.matches(element) }?.picture
            if (background != null) found.add(background)
            when (element.name) {
                "img" -> element.attribute("src")?.let(pictureAt)?.let { found.add(it) }
                "image" -> element.attribute("href")?.let(pictureAt)?.let { found.add(it) }
            }
            for (child in element.children) if (child is Element) visit(child)
        }
        visit(root)
        return DocPictures(found, offsets)
    }
}
