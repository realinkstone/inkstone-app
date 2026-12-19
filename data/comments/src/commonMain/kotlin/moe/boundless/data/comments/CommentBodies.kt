package moe.boundless.data.comments

/** What a comment's text shows as, beyond plain text. */
public object CommentBodies {
    private const val MAX_JUMBO = 3
    private const val ZWJ = 0x200D
    private const val VARIATION = 0xFE0F
    private const val KEYCAP = 0x20E3
    private const val SKIN_FROM = 0x1F3FB
    private const val SKIN_TO = 0x1F3FF
    private const val FLAG_FROM = 0x1F1E6
    private const val FLAG_TO = 0x1F1FF
    private const val SUPPLEMENTARY = 0x10000
    private const val HIGH_SURROGATE_FROM = 0xD800
    private const val HIGH_SURROGATE_TO = 0xDBFF
    private const val LOW_SURROGATE_FROM = 0xDC00
    private const val LOW_SURROGATE_TO = 0xDFFF
    private const val SURROGATE_SHIFT = 10

    private val IMAGE_EXTENSIONS = listOf(".gif", ".webp", ".png", ".jpg", ".jpeg")
    private val IMAGE_HOSTS = listOf("media.tenor.com", "c.tenor.com", "media1.tenor.com", "media.giphy.com", "i.giphy.com", "i.imgur.com")

    /**
     * Whether [body] is only one to three emoji, so a view can show it large the way a chat app does. Spaces between them are fine;
     * any letter, digit or other symbol makes it ordinary text.
     */
    public fun isJumboEmoji(body: String): Boolean {
        val points = codePoints(body.trim())
        if (points.isEmpty()) return false
        var clusters = 0
        var joined = false
        var index = 0
        while (index < points.size) {
            val point = points[index]
            when {
                point == ZWJ -> {
                    joined = true
                }

                point == VARIATION || point == KEYCAP || point in SKIN_FROM..SKIN_TO -> {
                    // A modifier belongs to the emoji before it.
                    if (clusters == 0) return false
                }

                point in FLAG_FROM..FLAG_TO -> {
                    // Two regional indicators make one flag.
                    if (!joined) clusters++
                    joined = false
                    if (index + 1 < points.size && points[index + 1] in FLAG_FROM..FLAG_TO) index++
                }

                isWhitespace(point) -> {
                    joined = false
                }

                isEmojiBase(point) -> {
                    if (!joined) clusters++
                    joined = false
                }

                else -> {
                    return false
                }
            }
            index++
        }
        return clusters in 1..MAX_JUMBO
    }

    /**
     * The address of an image to show when [body] is nothing but one link to a GIF or another picture: a direct image link, or a
     * Giphy page link, which names its image in the last part of its path. Other pages (a Tenor page, say) have no address to
     * derive, so they stay a link in the text.
     */
    public fun standaloneImageUrl(body: String): String? {
        val text = body.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val lower = text.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
        val rest = text.substringAfter("://").substringBefore('?').substringBefore('#')
        val host = rest.substringBefore('/').lowercase()
        val path = rest.substringAfter('/', "")
        giphyPage(host, path)?.let { return it }
        val last = path.substringAfterLast('/').lowercase()
        val image = IMAGE_EXTENSIONS.any { rest.lowercase().endsWith(it) } || (host in IMAGE_HOSTS && '.' in last)
        return if (image) text else null
    }

    // giphy.com/gifs/some-title-AbC123 names its image `AbC123`, which lives at media.giphy.com/media/AbC123/giphy.gif.
    private fun giphyPage(
        host: String,
        path: String,
    ): String? {
        if (host != "giphy.com" && host != "www.giphy.com") return null
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2 || parts[0] != "gifs") return null
        val id = parts[1].substringAfterLast('-')
        return if (id.isEmpty()) null else "https://media.giphy.com/media/$id/giphy.gif"
    }

    private fun codePoints(text: String): List<Int> {
        val out = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val unit = text[i].code
            if (unit in HIGH_SURROGATE_FROM..HIGH_SURROGATE_TO && i + 1 < text.length &&
                text[i + 1].code in LOW_SURROGATE_FROM..LOW_SURROGATE_TO
            ) {
                out += SUPPLEMENTARY + ((unit - HIGH_SURROGATE_FROM) shl SURROGATE_SHIFT) + (text[i + 1].code - LOW_SURROGATE_FROM)
                i += 2
            } else {
                out += unit
                i++
            }
        }
        return out
    }

    private fun isWhitespace(point: Int): Boolean = point == ' '.code || point == '\n'.code || point == '\t'.code || point == '\r'.code

    // The blocks emoji live in, plus the few loose symbols with an emoji form. A letter or a digit is never in them.
    private fun isEmojiBase(point: Int): Boolean =
        point in 0x1F300..0x1FAFF ||
            point in 0x2600..0x27BF ||
            point in 0x2300..0x23FF ||
            point in 0x2B00..0x2BFF ||
            point in 0x1F000..0x1F2FF ||
            point == 0x00A9 || point == 0x00AE || point == 0x203C || point == 0x2049 || point == 0x2122 || point == 0x2139 ||
            point in 0x2194..0x21AA || point == 0x3030 || point == 0x303D || point == 0x3297 || point == 0x3299
}
