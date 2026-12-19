package moe.boundless.desktop.ui.community

/** The small pure rules of the Community links, so a test pins them. */
internal object CommunityLogic {
    /** The slug a link names, from `boundless://guild/<slug>` or `https://boundless.moe/guild/<slug>`; null for any other text. */
    fun guildSlugOf(link: String): String? {
        val text = link.trim()
        val tail =
            when {
                text.startsWith("boundless://guild/", ignoreCase = true) -> text.substring("boundless://guild/".length)

                text.startsWith("https://boundless.moe/guild/", ignoreCase = true) -> text.substring("https://boundless.moe/guild/".length)

                text.startsWith(
                    "https://www.boundless.moe/guild/",
                    ignoreCase = true,
                ) -> text.substring("https://www.boundless.moe/guild/".length)

                else -> return null
            }
        val slug = tail.substringBefore('?').substringBefore('#').trim('/')
        return slug.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }?.lowercase()
    }
}
