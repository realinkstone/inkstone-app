package moe.boundless.desktop.ui.account

import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import org.koin.core.Koin

/**
 * Where a link to a profile goes. The reader's own opens the Profile page. Another person's has no page in the app (no platform has
 * one: the Android app shows the More tab), so it opens on boundless.moe in the browser, where the public profile lives.
 */
internal fun openProfileLink(
    username: String,
    koin: Koin,
    navigator: Navigator,
    notices: (String) -> Unit,
    browse: (String) -> Boolean = ExternalLinks::browse,
) {
    val own = (koin.get<AccountRepository>().state.value as? AccountState.SignedIn)?.profile?.username
    when {
        own != null && own.equals(username, ignoreCase = true) -> navigator.push(Route.Profile)
        !browse(publicProfileUrl(username)) -> notices("The profile page could not be opened.")
    }
}

/** The public page of a profile on the site. */
internal fun publicProfileUrl(username: String): String =
    "https://boundless.moe/u/" +
        java.net.URLEncoder
            .encode(username, "UTF-8")
            .replace("+", "%20")
