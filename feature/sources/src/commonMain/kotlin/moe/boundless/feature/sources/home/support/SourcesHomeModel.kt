package moe.boundless.feature.sources.home.support

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.data.sources.install.LaunchReport
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.home.InstalledSourceItem
import moe.boundless.feature.sources.home.LaunchReportItem
import moe.boundless.feature.sources.home.MoveDirection
import moe.boundless.feature.sources.home.PendingRepoItem
import moe.boundless.feature.sources.home.RepoItem
import moe.boundless.feature.sources.home.SourcesDestination
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.feature.sources.home.UpdateCheckStatus
import moe.boundless.feature.sources.home.WidenedHostsItem
import moe.boundless.feature.sources.matches

/**
 * Everything the Sources screen is made of before it is rendered: what the stores last said and what the reader did since.
 * The state holder changes this one value and renders it off the main thread, so two writers never race over the state.
 * [installed] and [repos] hold one entry per id and per address.
 */
internal data class SourcesHomeModel(
    val installed: List<InstalledSource> = emptyList(),
    val installedLoaded: Boolean = false,
    val repos: List<SavedRepo> = emptyList(),
    val reposLoaded: Boolean = false,
    val report: LaunchReport? = null,
    val mediumFilter: MediumFilter = MediumFilter.All,
    val addRepoUrl: String = "",
    val addRepoError: String? = null,
    /** The repository waiting for the reader to accept the terms, or null. */
    val pendingRepo: PendingRepoItem? = null,
    val updateCheck: UpdateCheckStatus = UpdateCheckStatus.Idle,
    /** The source whose own update check is running, or null. */
    val checkingUpdateId: String? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SourcesDestination>? = null,
)

/** The installed sources the medium filter lets through, in the repository's order: pinned first, then the reader's own. */
internal fun SourcesHomeModel.filteredInstalled(): List<InstalledSource> = installed.filter { mediumFilter.matches(it.medium) }

/**
 * The full order of all installed sources after [sourceId] swaps places with its neighbor in the filtered list, or null when it
 * cannot move that way: it is not shown, it is at an end of the list or it would cross from the pinned sources to the unpinned
 * ones. The repository lists pinned first, so a swap across that line could not take effect and is refused here instead.
 *
 * The swap is made in the full list, so a source the filter hides never changes its place relative to the others.
 */
internal fun SourcesHomeModel.orderAfterMove(
    sourceId: String,
    direction: MoveDirection,
): List<String>? {
    val shown = filteredInstalled()
    val index = shown.indexOfFirst { it.id == sourceId }
    if (index < 0 || !shown.canMove(index, direction)) return null
    val neighbor = shown[if (direction == MoveDirection.Up) index - 1 else index + 1]
    val order = installed.mapTo(ArrayList(installed.size)) { it.id }
    val from = order.indexOf(sourceId)
    val to = order.indexOf(neighbor.id)
    order[from] = neighbor.id
    order[to] = sourceId
    return order
}

private fun List<InstalledSource>.canMove(
    index: Int,
    direction: MoveDirection,
): Boolean {
    val neighbor = getOrNull(if (direction == MoveDirection.Up) index - 1 else index + 1) ?: return false
    return neighbor.pinned == this[index].pinned
}

/** The state the view shows for this model. Pure, so it can run on any thread. */
internal fun SourcesHomeModel.toUiState(): SourcesHomeUiState {
    val shown = filteredInstalled()
    return SourcesHomeUiState(
        installed =
            shown.mapIndexed { index, source ->
                source.toItem(
                    checkingUpdate = source.id == checkingUpdateId,
                    canMoveUp = shown.canMove(index, MoveDirection.Up),
                    canMoveDown = shown.canMove(index, MoveDirection.Down),
                )
            },
        installedCount = installed.size,
        mediumFilter = mediumFilter,
        repos = repos.map { RepoItem(url = it.url, name = it.name) },
        addRepoUrl = addRepoUrl,
        addRepoError = addRepoError,
        pendingRepo = pendingRepo,
        updateCheck = updateCheck,
        launchReport = report?.toItem(),
        isLoaded = installedLoaded && reposLoaded,
        message = message,
        navRequest = navRequest,
    )
}

private fun InstalledSource.toItem(
    checkingUpdate: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
): InstalledSourceItem =
    InstalledSourceItem(
        id = id,
        name = name,
        version = version,
        language = language,
        medium = medium,
        rating = effectiveRating,
        icon = iconUrl?.let { ImageRef(url = it, sourceId = id) },
        pinned = pinned,
        enabled = enabled,
        checkingUpdate = checkingUpdate,
        canMoveUp = canMoveUp,
        canMoveDown = canMoveDown,
    )

private fun LaunchReport.toItem(): LaunchReportItem =
    LaunchReportItem(
        updated = updated,
        widened = widenedHostsBySource.inNameOrder().map { (id, widened) -> WidenedHostsItem(id, widened.sourceName, widened.hosts) },
    )
