package moe.boundless.feature.social.shares

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.TitleShare
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.SharesRepository
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.social.friends.SocialPhase
import kotlin.time.Clock

/** Where the inbox asks the navigation layer to go. */
public sealed interface ShareInboxDestination {
    public data class OpenCard(
        val share: TitleShare,
        val box: ShareBox,
    ) : ShareInboxDestination
}

/**
 * Shared With You ([ShareBox.In]) or Sent ([ShareBox.Out]). [items] leaves out expired cards and, in the In box, cards the
 * reader's content rules hide. [unopened] is the server's count of unopened received cards less the unopened ones loaded here that
 * are not shown. A received card's cover is exposed only when its source is installed, enabled and not locked on this device: the
 * sender picked the cover host, so fetching it from any other card would tell that host the reader's address. Otherwise
 * `cover` is null and the UI shows a placeholder.
 */
public data class ShareInboxUiState(
    val box: ShareBox = ShareBox.In,
    val phase: SocialPhase = SocialPhase.Loading,
    val items: List<TitleShare> = emptyList(),
    val total: Int = 0,
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val unopened: Int = 0,
    val error: CommunityError? = null,
    val navRequest: NavRequest<ShareInboxDestination>? = null,
)

public sealed interface ShareInboxEvent {
    public data object Refresh : ShareInboxEvent

    public data object LoadMore : ShareInboxEvent

    public data class SetBox(
        val box: ShareBox,
    ) : ShareInboxEvent

    /** Opens the card with [id]. A received card shows as opened at once. */
    public data class Open(
        val id: String,
    ) : ShareInboxEvent

    /** Dismisses a received card or takes a sent one back. The row goes first and comes back if the server refuses. */
    public data class Remove(
        val id: String,
    ) : ShareInboxEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : ShareInboxEvent

    public data object DismissError : ShareInboxEvent
}

/** State holder of the share inbox. A late page for a list that was refreshed or switched since is dropped. */
public class ShareInboxViewModel internal constructor(
    private val shares: SharesRepository,
    content: ContentAccess,
    installed: InstalledSourceRepository,
    private val clock: Clock,
) : ScreenViewModel<ShareInboxUiState, ShareInboxEvent>() {
    private val mutableState = MutableStateFlow(ShareInboxUiState())
    override val state: StateFlow<ShareInboxUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var raw = emptyList<TitleShare>()
    private var serverUnopened = 0
    private var rules: ContentRules? = null
    private var sources = emptyList<InstalledSource>()
    private var generation = 0
    private val removing = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            combine(content.rules, installed.installed) { r, s -> r to s }.collect { (r, s) ->
                rules = r
                sources = s
                publish()
            }
        }
        load(reset = true)
    }

    override fun onEvent(event: ShareInboxEvent) {
        when (event) {
            ShareInboxEvent.Refresh -> {
                mutableState.update { it.copy(phase = if (it.items.isEmpty()) SocialPhase.Loading else it.phase, error = null) }
                load(reset = true)
            }

            ShareInboxEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != SocialPhase.Ready || now.loadingMore || !now.more) return
                mutableState.update { it.copy(loadingMore = true, error = null) }
                load(reset = false)
            }

            is ShareInboxEvent.SetBox -> {
                if (event.box == mutableState.value.box) return
                raw = emptyList()
                serverUnopened = 0
                mutableState.value = ShareInboxUiState(box = event.box)
                load(reset = true)
            }

            is ShareInboxEvent.Open -> {
                open(event.id)
            }

            is ShareInboxEvent.Remove -> {
                remove(event.id)
            }

            is ShareInboxEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }

            ShareInboxEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun open(id: String) {
        val share = raw.firstOrNull { it.id == id } ?: return
        val box = mutableState.value.box
        val fresh = box == ShareBox.In && !share.isOpened
        if (fresh) raw = raw.map { if (it.id == id) it.copy(openedAtMillis = clock.now().toEpochMilliseconds()) else it }
        // The card gets the share as it was: still unopened, so its holder is the one that tells the server.
        if (fresh) serverUnopened = (serverUnopened - 1).coerceAtLeast(0)
        publish { it.copy(navRequest = NavRequest(ids.next(), ShareInboxDestination.OpenCard(share, box))) }
    }

    private fun remove(id: String) {
        val index = raw.indexOfFirst { it.id == id }
        if (index < 0 || !removing.add(id)) return
        val gone = raw[index]
        val fresh = mutableState.value.box == ShareBox.In && !gone.isOpened
        raw = raw.filterNot { it.id == id }
        if (fresh) serverUnopened = (serverUnopened - 1).coerceAtLeast(0)
        publish { it.copy(total = (it.total - 1).coerceAtLeast(0), error = null) }
        val mine = generation
        viewModelScope.launch {
            val outcome = shares.remove(id)
            removing.remove(id)
            if (outcome is CommunityResult.Failure && mine == generation) {
                raw = raw.toMutableList().also { it.add(index.coerceAtMost(it.size), gone) }
                if (fresh) serverUnopened++
                publish { it.copy(total = it.total + 1, error = outcome.error) }
            }
        }
    }

    private fun load(reset: Boolean) {
        val mine = ++generation
        val box = mutableState.value.box
        val offset = if (reset) 0 else raw.size
        viewModelScope.launch {
            val outcome = shares.list(box, offset)
            if (mine != generation) return@launch
            when (outcome) {
                is CommunityResult.Success -> {
                    val page = outcome.value
                    raw = if (reset) page.items else raw + page.items.filter { s -> raw.none { it.id == s.id } }
                    serverUnopened = page.unopened
                    publish {
                        it.copy(phase = SocialPhase.Ready, total = page.total, more = page.more, loadingMore = false, error = null)
                    }
                }

                is CommunityResult.Failure -> {
                    publish {
                        if (reset) {
                            it.copy(phase = SocialPhase.Failed, loadingMore = false, error = outcome.error)
                        } else {
                            it.copy(loadingMore = false, error = outcome.error)
                        }
                    }
                }
            }
        }
    }

    private fun publish(change: (ShareInboxUiState) -> ShareInboxUiState = { it }) {
        val now = clock.now().toEpochMilliseconds()
        mutableState.update { old ->
            val next = change(old)
            val visible = raw.filter { shown(it, next.box, now) }
            val hiddenUnopened = if (next.box == ShareBox.In) raw.count { !it.isOpened && !shown(it, next.box, now) } else 0
            next.copy(
                items = visible.map { exposed(it, next.box) },
                unopened = (serverUnopened - hiddenUnopened).coerceAtLeast(0),
            )
        }
    }

    private fun exposed(
        share: TitleShare,
        box: ShareBox,
    ): TitleShare {
        if (box == ShareBox.Out || share.cover == null) return share
        val r = rules ?: return share.copy(cover = null)
        val source = sources.firstOrNull { it.id == share.series.sourceId }
        val usable = source != null && source.enabled && !source.builtIn && !r.isSourceLocked(source)
        return if (usable) share else share.copy(cover = null)
    }

    private fun shown(
        share: TitleShare,
        box: ShareBox,
        now: Long,
    ): Boolean {
        if (share.isExpired(now)) return false
        if (box == ShareBox.Out) return true
        val r = rules ?: return true
        val source = sources.firstOrNull { it.id == share.series.sourceId }
        return r.actionFor(share.series, source, share.rating) != ContentAction.Hide
    }
}
