package moe.boundless.feature.settings.moderation

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.runDetached
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.moderation.ModerationRepository

private const val CREATOR = "creator"
private const val SIGN_IN_AGAIN = "Sign in again to use the moderation panel."
private const val FAILED = "That did not work. Try again."

/**
 * State holder of the creator's moderation panel: every part of the website's creator panel (reports, held comments, the comment
 * archive, standing, the log, accounts and one account's page) with the actions it has. It opens only for the creator; the profile
 * decides, and the server says 404 to anyone else. Each part reads on first use and again when asked, a list grows page by page, and
 * an action changes what other parts show, so those read again when next opened.
 */
public class ModerationViewModel internal constructor(
    private val accounts: AccountRepository,
    private val moderation: ModerationRepository,
) : ScreenViewModel<ModerationUiState, ModerationEvent>() {
    private val mutableState = MutableStateFlow(ModerationUiState())
    override val state: StateFlow<ModerationUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val reads = HashMap<ModerationSection, Job>()
    private var accountRead: Job? = null
    private var profileAsked = false

    init {
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(access = ModerationAccess.SignedOut) } }) {
                accounts.state.collect(::onAccount)
            }
        }
    }

    override fun onEvent(event: ModerationEvent) {
        when (event) {
            is ModerationEvent.Select -> {
                select(event.section)
            }

            ModerationEvent.Refresh -> {
                refresh()
            }

            ModerationEvent.LoadMore -> {
                loadMore()
            }

            is ModerationEvent.SetReportStatus -> {
                mutableState.update { it.copy(reports = ReportsState(status = event.status, sort = it.reports.sort)) }
                read(ModerationSection.Reports)
            }

            is ModerationEvent.SetReportSort -> {
                mutableState.update { it.copy(reports = ReportsState(status = it.reports.status, sort = event.sort)) }
                read(ModerationSection.Reports)
            }

            is ModerationEvent.SetHeldSort -> {
                mutableState.update { it.copy(held = HeldState(sort = event.sort)) }
                read(ModerationSection.Held)
            }

            is ModerationEvent.SetCommentStatus -> {
                mutableState.update {
                    it.copy(
                        comments = CommentsState(status = event.status, query = it.comments.query, username = it.comments.username),
                    )
                }
                read(ModerationSection.Comments)
            }

            is ModerationEvent.SearchComments -> {
                mutableState.update {
                    it.copy(
                        comments = CommentsState(status = it.comments.status, query = event.query.trim(), username = event.username.trim()),
                    )
                }
                read(ModerationSection.Comments)
            }

            is ModerationEvent.SetLogAction -> {
                mutableState.update { it.copy(log = LogState(action = event.action, username = it.log.username)) }
                read(ModerationSection.Log)
            }

            is ModerationEvent.SearchLog -> {
                mutableState.update { it.copy(log = LogState(action = it.log.action, username = event.username.trim())) }
                read(ModerationSection.Log)
            }

            is ModerationEvent.SearchAccounts -> {
                mutableState.update {
                    it.copy(
                        accounts = AccountsState(query = event.query.trim(), filter = it.accounts.filter, sort = it.accounts.sort),
                    )
                }
                read(ModerationSection.Accounts)
            }

            is ModerationEvent.SetAccountFilter -> {
                mutableState.update {
                    it.copy(
                        accounts = AccountsState(query = it.accounts.query, filter = event.filter, sort = it.accounts.sort),
                    )
                }
                read(ModerationSection.Accounts)
            }

            is ModerationEvent.SetAccountSort -> {
                mutableState.update {
                    it.copy(
                        accounts = AccountsState(query = it.accounts.query, filter = it.accounts.filter, sort = event.sort),
                    )
                }
                read(ModerationSection.Accounts)
            }

            is ModerationEvent.OpenAccount -> {
                openAccount(event.username)
            }

            ModerationEvent.CloseAccount -> {
                accountRead?.cancel()
                mutableState.update { it.copy(account = null) }
            }

            is ModerationEvent.ResolveReport -> {
                act(event.reportId) { moderation.resolveReport(it, event.reportId) }
            }

            is ModerationEvent.RemoveComment -> {
                act(event.commentId) { moderation.removeComment(it, event.commentId, event.reason, event.clearReports) }
            }

            is ModerationEvent.ReleaseComment -> {
                act(event.commentId) { moderation.releaseComment(it, event.commentId, event.reason) }
            }

            is ModerationEvent.ClearReports -> {
                act(event.commentId) { moderation.clearReports(it, event.commentId) }
            }

            is ModerationEvent.Mute -> {
                act(event.userId) { moderation.mute(it, event.userId, event.length, event.reason) }
            }

            is ModerationEvent.Unmute -> {
                act(event.userId) { moderation.unmute(it, event.userId) }
            }

            is ModerationEvent.Ban -> {
                act(event.userId) { moderation.ban(it, event.userId, event.reason) }
            }

            is ModerationEvent.Unban -> {
                act(event.userId) { moderation.unban(it, event.userId) }
            }

            is ModerationEvent.ApplyStanding -> {
                act(event.username) { moderation.applyStanding(it, event.username.trim(), event.ban, event.length, event.reason) }
            }

            is ModerationEvent.SetVerified -> {
                act(event.username) { moderation.setVerified(it, event.username, event.verified) }
            }

            is ModerationEvent.SetPrivate -> {
                act(event.username) { moderation.setPrivate(it, event.username, event.isPrivate) }
            }

            is ModerationEvent.SetCanAnimate -> {
                act(event.username) { moderation.setCanAnimate(it, event.username, event.canAnimate) }
            }

            is ModerationEvent.SetBio -> {
                act(event.username) { moderation.setBio(it, event.username, event.bio) }
            }

            is ModerationEvent.RemoveAvatar -> {
                act(event.username) { moderation.removeAvatar(it, event.username) }
            }

            is ModerationEvent.RemoveBanner -> {
                act(event.username) { moderation.removeBanner(it, event.username) }
            }

            is ModerationEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    // ---- Access ------------------------------------------------------------------------------------------------------------------

    private suspend fun onAccount(account: AccountState) {
        when (account) {
            AccountState.Loading -> {
                mutableState.update { it.copy(access = ModerationAccess.Checking) }
            }

            AccountState.SignedOut -> {
                profileAsked = false
                mutableState.update { it.copy(access = ModerationAccess.SignedOut) }
            }

            is AccountState.SignedIn -> {
                val profile = account.profile
                if (profile == null) {
                    mutableState.update { it.copy(access = ModerationAccess.Checking) }
                    if (!profileAsked) {
                        profileAsked = true
                        accounts.refreshProfile()
                    }
                } else {
                    val creator = profile.role?.key == CREATOR
                    mutableState.update { it.copy(access = if (creator) ModerationAccess.Creator else ModerationAccess.NotCreator) }
                    if (creator) readIfStale(state.value.section)
                }
            }
        }
    }

    private val isCreator: Boolean get() = state.value.access == ModerationAccess.Creator

    // ---- Reading -----------------------------------------------------------------------------------------------------------------

    private fun select(section: ModerationSection) {
        mutableState.update { it.copy(section = section) }
        if (isCreator) readIfStale(section)
    }

    private fun refresh() {
        read(state.value.section)
        state.value.account?.let { openAccount(it.username) }
    }

    private fun loadMore() {
        val current = state.value
        when (current.section) {
            ModerationSection.Reports -> if (current.reports.hasMore && !current.reports.loadingMore) read(current.section, more = true)
            ModerationSection.Held -> if (current.held.hasMore && !current.held.loadingMore) read(current.section, more = true)
            ModerationSection.Comments -> if (current.comments.hasMore && !current.comments.loadingMore) read(current.section, more = true)
            ModerationSection.Log -> if (current.log.hasMore && !current.log.loadingMore) read(current.section, more = true)
            ModerationSection.Accounts -> if (current.accounts.hasMore && !current.accounts.loadingMore) read(current.section, more = true)
            ModerationSection.Overview, ModerationSection.Standing -> Unit
        }
    }

    private fun readIfStale(section: ModerationSection) {
        val phase = phaseOf(state.value, section)
        if (phase == SectionPhase.Idle || phase == SectionPhase.Failed) read(section)
    }

    private fun phaseOf(
        current: ModerationUiState,
        section: ModerationSection,
    ): SectionPhase =
        when (section) {
            ModerationSection.Overview -> current.overview.phase
            ModerationSection.Reports -> current.reports.phase
            ModerationSection.Held -> current.held.phase
            ModerationSection.Comments -> current.comments.phase
            ModerationSection.Standing -> current.standing.phase
            ModerationSection.Log -> current.log.phase
            ModerationSection.Accounts -> current.accounts.phase
        }

    // Reads a part from its first page, or its next page when [more]. A newer read of the same part cancels an older one, so a slow answer
    // to an old filter never lands over a newer one.
    private fun read(
        section: ModerationSection,
        more: Boolean = false,
    ) {
        reads[section]?.cancel()
        val before = state.value
        mutableState.update { markLoading(it, section, more) }
        reads[section] =
            viewModelScope.launch {
                val token = accounts.accessToken()
                if (token == null) {
                    mutableState.update { fail(it, section, SIGN_IN_AGAIN) }
                    return@launch
                }
                runDetached(onFailure = { mutableState.update { current -> fail(current, section, FAILED) } }) {
                    fetch(section, token, more, before)
                }
            }
    }

    private suspend fun fetch(
        section: ModerationSection,
        token: String,
        more: Boolean,
        before: ModerationUiState,
    ) {
        when (section) {
            ModerationSection.Overview -> {
                apply(moderation.overview(token), section) { current, value ->
                    current.copy(overview = OverviewState(value, SectionPhase.Ready))
                }
            }

            ModerationSection.Reports -> {
                val page = if (more) before.reports.page + 1 else 1
                apply(moderation.reports(token, before.reports.status, before.reports.sort, page), section) { current, result ->
                    val kept = if (more) current.reports.groups else emptyList()
                    val known = kept.mapNotNullTo(HashSet()) { it.comment?.id }
                    val added = result.rows.filter { it.comment?.id == null || it.comment?.id !in known }
                    current.copy(
                        reports =
                            current.reports.copy(
                                groups = kept + added,
                                total = result.total,
                                page = result.page,
                                pageCount = result.pageCount,
                                phase = SectionPhase.Ready,
                                loadingMore = false,
                                error = null,
                            ),
                    )
                }
            }

            ModerationSection.Held -> {
                val page = if (more) before.held.page + 1 else 1
                apply(moderation.held(token, before.held.sort, page), section) { current, result ->
                    val kept = if (more) current.held.rows else emptyList()
                    val known = kept.mapTo(HashSet()) { it.comment.id }
                    current.copy(
                        held =
                            current.held.copy(
                                rows = kept + result.rows.filter { it.comment.id !in known },
                                total = result.total,
                                page = result.page,
                                pageCount = result.pageCount,
                                phase = SectionPhase.Ready,
                                loadingMore = false,
                                error = null,
                            ),
                    )
                }
            }

            ModerationSection.Comments -> {
                val page = if (more) before.comments.page + 1 else 1
                val c = before.comments
                apply(moderation.comments(token, c.status, c.query, c.username, page), section) { current, result ->
                    val kept = if (more) current.comments.rows else emptyList()
                    val known = kept.mapTo(HashSet()) { it.id }
                    current.copy(
                        comments =
                            current.comments.copy(
                                rows = kept + result.page.rows.filter { it.id !in known },
                                counts = result.counts,
                                author = result.author,
                                total = result.page.total,
                                page = result.page.page,
                                pageCount = result.page.pageCount,
                                phase = SectionPhase.Ready,
                                loadingMore = false,
                                error = null,
                            ),
                    )
                }
            }

            ModerationSection.Standing -> {
                apply(moderation.standing(token), section) { current, value ->
                    current.copy(standing = StandingState(value, SectionPhase.Ready))
                }
            }

            ModerationSection.Log -> {
                val page = if (more) before.log.page + 1 else 1
                apply(moderation.log(token, before.log.action, before.log.username, page), section) { current, result ->
                    val kept = if (more) current.log.rows else emptyList()
                    val known = kept.mapTo(HashSet()) { it.id }
                    current.copy(
                        log =
                            current.log.copy(
                                rows = kept + result.page.rows.filter { it.id !in known },
                                counts = result.counts,
                                total = result.page.total,
                                page = result.page.page,
                                pageCount = result.page.pageCount,
                                phase = SectionPhase.Ready,
                                loadingMore = false,
                                error = null,
                            ),
                    )
                }
            }

            ModerationSection.Accounts -> {
                val page = if (more) before.accounts.page + 1 else 1
                val a = before.accounts
                apply(moderation.accounts(token, a.query, a.filter, a.sort, page), section) { current, result ->
                    val kept = if (more) current.accounts.rows else emptyList()
                    val known = kept.mapTo(HashSet()) { it.person.id }
                    current.copy(
                        accounts =
                            current.accounts.copy(
                                rows = kept + result.rows.filter { it.person.id !in known },
                                total = result.total,
                                page = result.page,
                                pageCount = result.pageCount,
                                phase = SectionPhase.Ready,
                                loadingMore = false,
                                error = null,
                            ),
                    )
                }
            }
        }
    }

    private fun <T> apply(
        outcome: Outcome<T>,
        section: ModerationSection,
        onSuccess: (ModerationUiState, T) -> ModerationUiState,
    ) {
        when (outcome) {
            is Outcome.Success -> mutableState.update { onSuccess(it, outcome.value) }
            is Outcome.Failure -> mutableState.update { fail(it, section, outcome.error.message) }
        }
    }

    // A first read with rows already on screen keeps them while it runs; only an empty part shows the loading state.
    private fun markLoading(
        current: ModerationUiState,
        section: ModerationSection,
        more: Boolean,
    ): ModerationUiState =
        when (section) {
            ModerationSection.Overview -> {
                current.copy(overview = current.overview.copy(phase = loadingPhase(current.overview.overview != null), error = null))
            }

            ModerationSection.Reports -> {
                current.copy(
                    reports =
                        current.reports.copy(
                            phase = if (more) current.reports.phase else loadingPhase(current.reports.groups.isNotEmpty()),
                            loadingMore = more,
                            error = null,
                        ),
                )
            }

            ModerationSection.Held -> {
                current.copy(
                    held =
                        current.held.copy(
                            phase = if (more) current.held.phase else loadingPhase(current.held.rows.isNotEmpty()),
                            loadingMore = more,
                            error = null,
                        ),
                )
            }

            ModerationSection.Comments -> {
                current.copy(
                    comments =
                        current.comments.copy(
                            phase = if (more) current.comments.phase else loadingPhase(current.comments.rows.isNotEmpty()),
                            loadingMore = more,
                            error = null,
                        ),
                )
            }

            ModerationSection.Standing -> {
                current.copy(standing = current.standing.copy(phase = loadingPhase(current.standing.standing != null), error = null))
            }

            ModerationSection.Log -> {
                current.copy(
                    log =
                        current.log.copy(
                            phase = if (more) current.log.phase else loadingPhase(current.log.rows.isNotEmpty()),
                            loadingMore = more,
                            error = null,
                        ),
                )
            }

            ModerationSection.Accounts -> {
                current.copy(
                    accounts =
                        current.accounts.copy(
                            phase = if (more) current.accounts.phase else loadingPhase(current.accounts.rows.isNotEmpty()),
                            loadingMore = more,
                            error = null,
                        ),
                )
            }
        }

    private fun loadingPhase(hasRows: Boolean): SectionPhase = if (hasRows) SectionPhase.Ready else SectionPhase.Loading

    private fun fail(
        current: ModerationUiState,
        section: ModerationSection,
        message: String,
    ): ModerationUiState =
        when (section) {
            ModerationSection.Overview -> {
                current.copy(overview = current.overview.copy(phase = SectionPhase.Failed, error = message))
            }

            ModerationSection.Reports -> {
                current.copy(
                    reports = current.reports.copy(phase = SectionPhase.Failed, loadingMore = false, error = message),
                )
            }

            ModerationSection.Held -> {
                current.copy(
                    held = current.held.copy(phase = SectionPhase.Failed, loadingMore = false, error = message),
                )
            }

            ModerationSection.Comments -> {
                current.copy(
                    comments = current.comments.copy(phase = SectionPhase.Failed, loadingMore = false, error = message),
                )
            }

            ModerationSection.Standing -> {
                current.copy(standing = current.standing.copy(phase = SectionPhase.Failed, error = message))
            }

            ModerationSection.Log -> {
                current.copy(log = current.log.copy(phase = SectionPhase.Failed, loadingMore = false, error = message))
            }

            ModerationSection.Accounts -> {
                current.copy(
                    accounts = current.accounts.copy(phase = SectionPhase.Failed, loadingMore = false, error = message),
                )
            }
        }

    private fun openAccount(username: String) {
        accountRead?.cancel()
        mutableState.update {
            // The same account opened again keeps what it showed while it reads, so a change does not blank the page.
            val kept = it.account?.takeIf { open -> open.username == username }?.detail
            it.copy(
                account =
                    AccountPanelState(
                        username,
                        detail = kept,
                        phase =
                            if (kept !=
                                null
                            ) {
                                SectionPhase.Ready
                            } else {
                                SectionPhase.Loading
                            },
                    ),
            )
        }
        accountRead =
            viewModelScope.launch {
                val token = accounts.accessToken()
                if (token == null) {
                    mutableState.update { it.copy(account = it.account?.copy(phase = SectionPhase.Failed, error = SIGN_IN_AGAIN)) }
                    return@launch
                }
                runDetached(
                    onFailure = {
                        mutableState.update {
                            it.copy(
                                account = it.account?.copy(phase = SectionPhase.Failed, error = FAILED),
                            )
                        }
                    },
                ) {
                    when (val result = moderation.account(token, username)) {
                        is Outcome.Success -> {
                            mutableState.update {
                                if (it.account?.username ==
                                    username
                                ) {
                                    it.copy(account = AccountPanelState(username, result.value, SectionPhase.Ready))
                                } else {
                                    it
                                }
                            }
                        }

                        is Outcome.Failure -> {
                            mutableState.update {
                                if (it.account?.username == username) {
                                    it.copy(account = it.account.copy(phase = SectionPhase.Failed, error = result.error.message))
                                } else {
                                    it
                                }
                            }
                        }
                    }
                }
            }
    }

    // ---- Actions -----------------------------------------------------------------------------------------------------------------

    // One action: its control is held while it runs, the sentence the server answers with is shown, and every part reads again so the
    // queue it came out of, the standing and the counts all agree. Parts not in front read again when they are next opened.
    private fun act(
        key: String,
        call: suspend (String) -> Outcome<String>,
    ) {
        if (key in state.value.busy) return
        mutableState.update { it.copy(busy = it.busy + key) }
        viewModelScope.launch {
            val token = accounts.accessToken()
            if (token == null) {
                finish(key, SIGN_IN_AGAIN, isError = true)
                return@launch
            }
            runDetached(onFailure = { finish(key, FAILED, isError = true) }) {
                when (val result = call(token)) {
                    is Outcome.Success -> {
                        finish(key, result.value, isError = false)
                        changed()
                    }

                    is Outcome.Failure -> {
                        finish(key, result.error.message, isError = true)
                    }
                }
            }
        }
    }

    private fun finish(
        key: String,
        text: String,
        isError: Boolean,
    ) {
        mutableState.update { it.copy(busy = it.busy - key, message = UserMessage(ids.next(), text, isError)) }
    }

    // Everything an action may have changed is marked to read again, and what is in front reads at once.
    private fun changed() {
        mutableState.update {
            it.copy(
                overview = it.overview.copy(phase = stale(it.overview.phase)),
                reports = it.reports.copy(phase = stale(it.reports.phase)),
                held = it.held.copy(phase = stale(it.held.phase)),
                comments = it.comments.copy(phase = stale(it.comments.phase)),
                standing = it.standing.copy(phase = stale(it.standing.phase)),
                log = it.log.copy(phase = stale(it.log.phase)),
                accounts = it.accounts.copy(phase = stale(it.accounts.phase)),
            )
        }
        readIfStale(state.value.section)
        if (state.value.section != ModerationSection.Overview) readIfStale(ModerationSection.Overview)
        state.value.account?.let { openAccount(it.username) }
    }

    private fun stale(phase: SectionPhase): SectionPhase = if (phase == SectionPhase.Ready) SectionPhase.Idle else phase
}
