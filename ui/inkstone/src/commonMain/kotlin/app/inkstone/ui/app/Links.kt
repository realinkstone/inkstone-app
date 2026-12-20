package app.inkstone.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.feature.shell.AppLinkRequests
import org.koin.compose.koinInject

/** Addresses the app points people to. Inkstone ships with no repository, so these are only ever links. */
public object InkLinks {
    public const val WEBSITE: String = "https://inkstone.web.app"
    public const val DOCS: String = "https://inkstone.web.app/docs"
    public const val SOURCE_CODE: String = "https://github.com/realinkstone/inkstone-extensions"
    public const val COPYRIGHT: String = "https://inkstone.web.app/copyright"
}

/** A repository address that arrived in a link and waits for the Extensions page to ask about it. */
internal object PendingRepoLink {
    private val address = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> get() = address

    fun offer(url: String) {
        address.value = url
    }

    fun take(): String? = address.value.also { address.value = null }
}

/**
 * Reads the links the platform queued (inkstone://addrepo?url=..., the website's Add to Inkstone button) and acts on the
 * ones this app knows. Adding a repository still asks first: the link only fills in the address.
 */
@Composable
internal fun LinkInbox(nav: InkNavigator) {
    val requests = koinInject<AppLinkRequests>()
    val pending by requests.pending.collectAsState()
    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        for (text in requests.drain()) {
            when (val link = AppLinkParser.parse(text)) {
                is AppLink.AddRepository -> {
                    PendingRepoLink.offer(link.url)
                    nav.select(InkTab.Extensions)
                }

                is AppLink.Search -> {
                    nav.select(InkTab.Search)
                }

                is AppLink.OpenSeries -> {
                    nav.push(InkPage.Series(link.series))
                }

                AppLink.ContinueReading -> {
                    nav.select(InkTab.Library)
                }

                // Notifications and shortcuts open a tab or a page by name.
                is AppLink.OpenTab -> {
                    nav.select(
                        when (link.tab) {
                            AppTab.Library -> InkTab.Library
                            AppTab.Browse -> InkTab.Discover
                            AppTab.Search -> InkTab.Search
                            AppTab.History -> InkTab.History
                            AppTab.Updates -> InkTab.Updates
                            AppTab.Upcoming -> InkTab.Upcoming
                            else -> InkTab.You
                        },
                    )
                }

                is AppLink.OpenPage -> {
                    when (link.page) {
                        LinkPage.RecentUpdates -> {
                            nav.select(InkTab.Updates)
                        }

                        LinkPage.Upcoming -> {
                            nav.select(InkTab.Upcoming)
                        }

                        LinkPage.Downloads -> {
                            nav.select(InkTab.You)
                            nav.push(InkPage.Settings(InkSettings.Downloads))
                        }

                        LinkPage.Statistics -> {
                            nav.select(InkTab.You)
                        }
                    }
                }

                else -> {}
            }
        }
    }
}
