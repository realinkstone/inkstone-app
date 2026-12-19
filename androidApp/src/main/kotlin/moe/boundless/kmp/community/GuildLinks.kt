package moe.boundless.kmp.community

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI

/**
 * The links that name a guild: `boundless://guild/SLUG` and `https://boundless.moe/guild/SLUG`, the shapes the Discord embeds carry.
 * A slug is the guild's lowercase tag, so anything else in that place is no guild link and goes on to the general link parser.
 */
internal object GuildLinks {
    private val SLUG = Regex("[A-Za-z0-9_-]{1,32}")

    /** The slug a link names, lowercased, or null when it names no guild. */
    fun slug(link: String?): String? {
        if (link.isNullOrBlank()) return null
        val uri = runCatching { URI(link.trim()) }.getOrNull() ?: return null
        val named =
            when {
                uri.scheme.equals("boundless", ignoreCase = true) && uri.host.equals("guild", ignoreCase = true) -> {
                    uri.path
                        .orEmpty()
                        .trim('/')
                        .substringBefore('/')
                }

                (uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) &&
                    uri.host.equals("boundless.moe", ignoreCase = true) &&
                    uri.path.orEmpty().startsWith("/guild/") -> {
                    uri.path
                        .orEmpty()
                        .removePrefix("/guild/")
                        .trim('/')
                        .substringBefore('/')
                }

                else -> {
                    return null
                }
            }
        return named.takeIf { SLUG.matches(it) }?.lowercase()
    }
}

/** The guild a link asked for, held until the shell has a back stack to open it on, as the link mailbox of the shell does. */
internal object GuildLinkRequests {
    private val mutable = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = mutable.asStateFlow()

    fun offer(slug: String) {
        mutable.value = slug
    }

    /** Takes [slug] off the mailbox, unless a newer one has come in meanwhile. */
    fun consume(slug: String) {
        mutable.compareAndSet(slug, null)
    }
}
