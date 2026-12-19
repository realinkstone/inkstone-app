package moe.boundless.data.local.format

/**
 * The reading text of a chapter's markup. Block tags each start their own paragraph, separated by a blank line; a `br` is a line
 * break; every other tag is inline and adds nothing, so `H<sub>2</sub>O` stays "H2O". Runs of white space collapse to one space
 * (except inside `pre`), so a paragraph an editor wrapped over several lines is still one paragraph.
 */
internal object BlockText {
    private val BLOCKS =
        setOf(
            "p",
            "div",
            "section",
            "article",
            "header",
            "footer",
            "li",
            "ul",
            "ol",
            "h1",
            "h2",
            "h3",
            "h4",
            "h5",
            "h6",
            "blockquote",
            "pre",
            "table",
            "tr",
        )

    fun of(root: Element): String {
        val out = StringBuilder()

        fun visit(
            node: Node,
            preformatted: Boolean,
        ) {
            when (node) {
                is Text -> {
                    out.append(if (preformatted) node.text else node.text.replace(WHITE_SPACE, " "))
                }

                is Element -> {
                    if (node.name == "script" || node.name == "style") return
                    if (node.name == "br") {
                        out.append('\n')
                        return
                    }
                    val block = node.name in BLOCKS
                    if (block) out.append("\n\n")
                    val pre = preformatted || node.name == "pre"
                    for (child in node.children) visit(child, pre)
                    if (block) out.append("\n\n")
                }
            }
        }
        for (child in root.children) visit(child, false)
        return out
            .toString()
            .replace(TABS, " ")
            .replace(SPACES_AROUND_NEWLINE, "\n")
            .replace(MANY_NEWLINES, "\n\n")
            .trim()
    }

    // The text and where things in it start, for a book split into chapters. It reads the same text as [of]: the markup is walked the
    // same way and the white space rules are the same, but each place the chapters care about (a wanted element id, a heading) is
    // written into the text as a private marker, and found again once the text is normalised.
    fun extract(
        root: Element,
        wantedIds: Set<String> = emptySet(),
        breakNames: Set<String> = emptySet(),
    ): EpubDocText {
        val raw = StringBuilder()

        class Marker(
            val anchor: String?,
            val level: Int,
            val title: String,
        )
        val markers = ArrayList<Marker>()

        fun mark(marker: Marker) {
            raw.append(MARK_OPEN).append(markers.size).append(MARK_CLOSE)
            markers += marker
        }

        fun visit(
            node: Node,
            preformatted: Boolean,
        ) {
            when (node) {
                is Text -> {
                    val text = if (preformatted) node.text else node.text.replace(WHITE_SPACE, " ")
                    raw.append(text.replace(MARK_OPEN.toString(), "").replace(MARK_CLOSE.toString(), ""))
                }

                is Element -> {
                    if (node.name == "script" || node.name == "style") return
                    if (node.name == "br") {
                        raw.append('\n')
                        return
                    }
                    if (node.name in breakNames) {
                        mark(Marker(null, BREAK_LEVEL, ""))
                        return
                    }
                    val id = node.attribute("id")
                    if (!id.isNullOrEmpty() && id in wantedIds) mark(Marker(id, 0, ""))
                    val level = HEADING_LEVEL[node.name]
                    if (level != null) mark(Marker(null, level, node.innerText.replace(ANY_WHITE_SPACE, " ").trim()))
                    val block = node.name in BLOCKS
                    if (block) raw.append("\n\n")
                    val pre = preformatted || node.name == "pre"
                    for (child in node.children) visit(child, pre)
                    if (block) raw.append("\n\n")
                }
            }
        }
        for (child in root.children) visit(child, false)

        // Normalise as [of] does (runs of spaces collapse, spaces beside a newline go, three or more newlines become two, the ends
        // are trimmed), but note where each marker lands.
        val out = StringBuilder()
        val positions = IntArray(markers.size)
        var pendingSpace = false
        var newlines = 0
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == MARK_OPEN -> {
                    val end = raw.indexOf(MARK_CLOSE.toString(), i)
                    positions[raw.substring(i + 1, end).toInt()] = out.length
                    i = end
                }

                c == ' ' || c == '\t' -> {
                    if (out.isNotEmpty() && newlines == 0) pendingSpace = true
                }

                c == '\n' -> {
                    pendingSpace = false
                    if (out.isNotEmpty() && newlines < 2) {
                        out.append('\n')
                        newlines++
                    }
                }

                else -> {
                    if (pendingSpace) out.append(' ')
                    pendingSpace = false
                    out.append(c)
                    newlines = 0
                }
            }
            i++
        }
        val whole = out.toString()
        val text = whole.trim()
        val lead = whole.length - whole.trimStart().length

        fun place(offset: Int): Int = (offset - lead).coerceIn(0, text.length)
        val anchors = LinkedHashMap<String, Int>()
        val headings = ArrayList<EpubHeading>()
        val breaks = ArrayList<Int>()
        markers.forEachIndexed { index, marker ->
            when {
                marker.anchor != null -> anchors.getOrPut(marker.anchor) { place(positions[index]) }
                marker.level == BREAK_LEVEL -> breaks += place(positions[index])
                else -> headings += EpubHeading(place(positions[index]), marker.level, marker.title)
            }
        }
        return EpubDocText(text, anchors, headings, breaks)
    }

    private const val BREAK_LEVEL = -1
    private const val MARK_OPEN = '\uE000'
    private const val MARK_CLOSE = '\uE001'
    private val HEADING_LEVEL = mapOf("h1" to 1, "h2" to 2, "h3" to 3, "h4" to 4)
    private val ANY_WHITE_SPACE = Regex("""\s+""")

    private val WHITE_SPACE = Regex("""[ \t\r\n\u000C]+""")
    private val TABS = Regex("[ \t]+")
    private val SPACES_AROUND_NEWLINE = Regex(" *\n *")
    private val MANY_NEWLINES = Regex("\n{3,}")
}
