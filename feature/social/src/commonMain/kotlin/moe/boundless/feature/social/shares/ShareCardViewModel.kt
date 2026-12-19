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
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.TitleShare
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.SharesRepository
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock

/** Where one opened card asks the navigation layer to go. */
public sealed interface ShareCardDestination {
    /** The series page. [resume] true continues where the reader left off (Start Reading), false just shows the title. */
    public data class OpenSeries(
        val series: SeriesRef,
        val resume: Boolean,
    ) : ShareCardDestination

    /** Search every source for [title], for a card whose source the reader does not have. */
    public data class SearchFor(
        val title: String,
    ) : ShareCardDestination

    /** The card is gone: close it. */
    public data object Close : ShareCardDestination
}

/**
 * One opened card. [sourceAvailable] is true when the share's source is installed and enabled; without it Start Reading and Open
 * Title do nothing and the card offers Find in My Sources ([canFind]). [hidden] and [blurred] come from the reader's content rules
 * for the share's rating and the source's rating floor: a hidden card is not shown, a blurred one hides its cover and synopsis
 * until tapped. [saveFailed] is set when Add to Library did not work. A received card's cover is withheld (`share.cover` is null)
 * unless the source is installed, enabled and not locked here, so the sender's cover host is never contacted otherwise; Add to
 * Library then saves no cover either.
 */
public data class ShareCardUiState(
    val share: TitleShare,
    val box: ShareBox = ShareBox.In,
    val daysLeft: Int = 0,
    val sourceAvailable: Boolean = false,
    val canFind: Boolean = true,
    val inLibrary: Boolean = false,
    val hidden: Boolean = false,
    val blurred: Boolean = false,
    val adding: Boolean = false,
    val removing: Boolean = false,
    val saveFailed: Boolean = false,
    val error: CommunityError? = null,
    val navRequest: NavRequest<ShareCardDestination>? = null,
)

public sealed interface ShareCardEvent {
    public data object StartReading : ShareCardEvent

    public data object OpenTitle : ShareCardEvent

    public data object AddToLibrary : ShareCardEvent

    public data object FindInSources : ShareCardEvent

    /** Dismisses a received card or takes a sent one back, then closes. */
    public data object Remove : ShareCardEvent

    public data class NavHandled(
        val id: Long,
    ) : ShareCardEvent

    public data object DismissError : ShareCardEvent
}

/** State holder of one share card. A received card is marked opened once, when the holder is made. */
public class ShareCardViewModel internal constructor(
    share: TitleShare,
    private val box: ShareBox,
    private val shares: SharesRepository,
    private val installed: InstalledSourceRepository,
    private val library: LibraryRepository,
    content: ContentAccess,
    private val clock: Clock,
) : ScreenViewModel<ShareCardUiState, ShareCardEvent>() {
    private val coverUrl = share.cover
    private val mutableState =
        MutableStateFlow(
            ShareCardUiState(
                share = if (box == ShareBox.In) share.copy(cover = null) else share,
                box = box,
                daysLeft = share.daysLeft(clock.now().toEpochMilliseconds()),
            ),
        )
    override val state: StateFlow<ShareCardUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var source: InstalledSource? = null

    init {
        val series = share.series
        viewModelScope.launch {
            combine(content.rules, installed.installed, library.observeSaved(series)) { rules, sources, saved ->
                val own = sources.firstOrNull { it.id == series.sourceId }
                source = own
                val action = rules.actionFor(series, own, share.rating)
                val usable = own != null && own.enabled && !own.builtIn && !rules.isSourceLocked(own)
                mutableState.update {
                    it.copy(
                        share = if (box == ShareBox.In) it.share.copy(cover = coverUrl.takeIf { usable }) else it.share,
                        sourceAvailable = usable,
                        canFind = !usable,
                        inLibrary = saved,
                        hidden = action == ContentAction.Hide,
                        blurred = action == ContentAction.Blur,
                    )
                }
            }.collect {}
        }
        if (box == ShareBox.In && !share.isOpened) markOpened(share.id)
    }

    override fun onEvent(event: ShareCardEvent) {
        when (event) {
            ShareCardEvent.StartReading -> {
                openSeries(resume = true)
            }

            ShareCardEvent.OpenTitle -> {
                openSeries(resume = false)
            }

            ShareCardEvent.AddToLibrary -> {
                add()
            }

            ShareCardEvent.FindInSources -> {
                navigate(ShareCardDestination.SearchFor(mutableState.value.share.title))
            }

            ShareCardEvent.Remove -> {
                remove()
            }

            is ShareCardEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }

            ShareCardEvent.DismissError -> {
                mutableState.update { it.copy(error = null, saveFailed = false) }
            }
        }
    }

    private fun markOpened(id: String) {
        viewModelScope.launch {
            if (shares.open(id) is CommunityResult.Success) {
                val at = clock.now().toEpochMilliseconds()
                mutableState.update { it.copy(share = it.share.copy(openedAtMillis = it.share.openedAtMillis ?: at)) }
            }
        }
    }

    private fun openSeries(resume: Boolean) {
        val now = mutableState.value
        if (!now.sourceAvailable || now.hidden) return
        navigate(ShareCardDestination.OpenSeries(now.share.series, resume))
    }

    private fun add() {
        val now = mutableState.value
        if (now.adding || now.inLibrary || now.hidden) return
        val share = now.share
        mutableState.update { it.copy(adding = true, saveFailed = false) }
        viewModelScope.launch {
            // No chapter total: the first count the reader's own list brings is the quiet baseline, never news.
            val entry =
                NewLibraryEntry(
                    series = share.series,
                    sourceLabel = source?.name ?: share.sourceName,
                    title = share.title,
                    coverUrl = share.cover,
                    contentRating = share.rating,
                    medium = if (share.novel) SourceMedium.Novel else SourceMedium.Comics,
                )
            val failed = library.add(entry) is Outcome.Failure
            mutableState.update { it.copy(adding = false, saveFailed = failed) }
        }
    }

    private fun remove() {
        val now = mutableState.value
        if (now.removing) return
        mutableState.update { it.copy(removing = true, error = null) }
        viewModelScope.launch {
            when (val outcome = shares.remove(now.share.id)) {
                is CommunityResult.Success -> {
                    mutableState.update {
                        it.copy(removing = false, navRequest = NavRequest(ids.next(), ShareCardDestination.Close))
                    }
                }

                is CommunityResult.Failure -> {
                    mutableState.update { it.copy(removing = false, error = outcome.error) }
                }
            }
        }
    }

    private fun navigate(destination: ShareCardDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }
}
