package moe.boundless.kmp.community

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser

/**
 * `boundless://friends`, the link of the "A friend shared a title" push. The shell shows the Community tab; this asks that tab to
 * land on its Friends segment, and waits for it if it is not composed yet.
 */
internal object FriendsLinkRequests {
    private val mutable = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = mutable.asStateFlow()

    /** Asks for the Friends segment when [link] is the friends link. */
    fun offerIfFriends(link: String?) {
        if (link.isNullOrBlank()) return
        if (AppLinkParser.parse(link) == AppLink.OpenFriends) mutable.value = true
    }

    fun consume() {
        mutable.value = false
    }
}
