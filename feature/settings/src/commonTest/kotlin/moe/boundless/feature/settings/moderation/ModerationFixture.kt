package moe.boundless.feature.settings.moderation

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.account.AccountRole
import moe.boundless.data.account.AccountState
import moe.boundless.data.moderation.AccountDetail
import moe.boundless.data.moderation.AccountFilter
import moe.boundless.data.moderation.AccountRow
import moe.boundless.data.moderation.AccountSort
import moe.boundless.data.moderation.CommentArchive
import moe.boundless.data.moderation.CommentStatus
import moe.boundless.data.moderation.HeldComment
import moe.boundless.data.moderation.HeldSort
import moe.boundless.data.moderation.LogAction
import moe.boundless.data.moderation.ModeratedComment
import moe.boundless.data.moderation.ModerationLog
import moe.boundless.data.moderation.ModerationPage
import moe.boundless.data.moderation.ModerationPerson
import moe.boundless.data.moderation.ModerationRepository
import moe.boundless.data.moderation.MuteLength
import moe.boundless.data.moderation.PanelOverview
import moe.boundless.data.moderation.ReportGroup
import moe.boundless.data.moderation.ReportSort
import moe.boundless.data.moderation.ReportStatus
import moe.boundless.data.moderation.Standing
import moe.boundless.feature.settings.account.ANN_PROFILE
import moe.boundless.feature.settings.account.ANN_SESSION
import moe.boundless.feature.settings.account.FakeAccounts
import moe.boundless.feature.settings.runSettingsScreenTest

internal val CREATOR_PROFILE = ANN_PROFILE.copy(role = AccountRole("creator", "Creator", ""))

internal val MEMBER_PROFILE = ANN_PROFILE.copy(role = AccountRole("member", "Member", ""))

internal fun person(name: String) = ModerationPerson("id-$name", name, name.replaceFirstChar(Char::uppercase), null)

internal fun comment(id: String) = ModeratedComment(id, "body $id", "visible", 0L, "t", null, 0, null, null, false, null, 0, null)

internal fun group(commentId: String) = ReportGroup(comment(commentId), null, 1, 1, null, null, emptyList())

internal val EMPTY_OVERVIEW = PanelOverview(1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0)

/** A [ModerationRepository] a test steers: each queue is answered a page at a time, and every call made is recorded. */
internal class FakeModeration : ModerationRepository {
    val calls = mutableListOf<String>()
    var reportPages: List<List<ReportGroup>> = listOf(emptyList())
    var failWith: AppError? = null
    var actionAnswer: Outcome<String> = Outcome.Success("Done.")

    private fun record(call: String) {
        calls += call
    }

    override suspend fun overview(accessToken: String): Outcome<PanelOverview> {
        record("overview")
        return failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(EMPTY_OVERVIEW)
    }

    override suspend fun reports(
        accessToken: String,
        status: ReportStatus,
        sort: ReportSort,
        page: Int,
    ): Outcome<ModerationPage<ReportGroup>> {
        record("reports ${status.key} ${sort.key} $page")
        failWith?.let { return Outcome.Failure(it) }
        val rows = reportPages.getOrElse(page - 1) { emptyList() }
        return Outcome.Success(ModerationPage(rows, reportPages.sumOf { it.size }, page, reportPages.size))
    }

    override suspend fun held(
        accessToken: String,
        sort: HeldSort,
        page: Int,
    ): Outcome<ModerationPage<HeldComment>> {
        record("held ${sort.key} $page")
        return Outcome.Success(ModerationPage(emptyList(), 0, page, 1))
    }

    override suspend fun comments(
        accessToken: String,
        status: CommentStatus,
        query: String,
        username: String,
        page: Int,
    ): Outcome<CommentArchive> {
        record("comments ${status.key} '$query' '$username' $page")
        return Outcome.Success(CommentArchive(ModerationPage(emptyList(), 0, page, 1), null, null))
    }

    override suspend fun standing(accessToken: String): Outcome<Standing> {
        record("standing")
        return Outcome.Success(Standing(emptyList(), emptyList(), emptyList()))
    }

    override suspend fun log(
        accessToken: String,
        action: LogAction?,
        username: String,
        page: Int,
    ): Outcome<ModerationLog> {
        record("log ${action?.key} '$username' $page")
        return Outcome.Success(ModerationLog(ModerationPage(emptyList(), 0, page, 1), emptyMap()))
    }

    override suspend fun accounts(
        accessToken: String,
        query: String,
        filter: AccountFilter,
        sort: AccountSort,
        page: Int,
    ): Outcome<ModerationPage<AccountRow>> {
        record("accounts '$query' ${filter.key} ${sort.key} $page")
        return Outcome.Success(ModerationPage(emptyList(), 0, page, 1))
    }

    override suspend fun account(
        accessToken: String,
        username: String,
    ): Outcome<AccountDetail> {
        record("account $username")
        return Outcome.Failure(AppError.Http(404, "That account does not exist."))
    }

    override suspend fun resolveReport(
        accessToken: String,
        reportId: String,
    ): Outcome<String> = act("resolve $reportId")

    override suspend fun removeComment(
        accessToken: String,
        commentId: String,
        reason: String?,
        clearReports: Boolean,
    ): Outcome<String> = act("remove $commentId '${reason.orEmpty()}' $clearReports")

    override suspend fun releaseComment(
        accessToken: String,
        commentId: String,
        reason: String?,
    ): Outcome<String> = act("release $commentId")

    override suspend fun clearReports(
        accessToken: String,
        commentId: String,
    ): Outcome<String> = act("clear $commentId")

    override suspend fun mute(
        accessToken: String,
        userId: String,
        length: MuteLength,
        reason: String?,
    ): Outcome<String> = act("mute $userId ${length.token}")

    override suspend fun unmute(
        accessToken: String,
        userId: String,
    ): Outcome<String> = act("unmute $userId")

    override suspend fun ban(
        accessToken: String,
        userId: String,
        reason: String?,
    ): Outcome<String> = act("ban $userId")

    override suspend fun unban(
        accessToken: String,
        userId: String,
    ): Outcome<String> = act("unban $userId")

    override suspend fun applyStanding(
        accessToken: String,
        username: String,
        ban: Boolean,
        length: MuteLength,
        reason: String?,
    ): Outcome<String> = act("apply $username $ban ${length.token}")

    override suspend fun setVerified(
        accessToken: String,
        username: String,
        verified: Boolean,
    ): Outcome<String> = act("verified $username $verified")

    override suspend fun setPrivate(
        accessToken: String,
        username: String,
        isPrivate: Boolean,
    ): Outcome<String> = act("private $username $isPrivate")

    override suspend fun setCanAnimate(
        accessToken: String,
        username: String,
        canAnimate: Boolean,
    ): Outcome<String> = act("animate $username $canAnimate")

    override suspend fun setBio(
        accessToken: String,
        username: String,
        bio: String,
    ): Outcome<String> = act("bio $username '$bio'")

    override suspend fun removeAvatar(
        accessToken: String,
        username: String,
    ): Outcome<String> = act("avatar $username")

    override suspend fun removeBanner(
        accessToken: String,
        username: String,
    ): Outcome<String> = act("banner $username")

    private fun act(call: String): Outcome<String> {
        record(call)
        return actionAnswer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class ModerationFixture(
    private val dispatcher: TestDispatcher,
    val accounts: FakeAccounts,
    val moderation: FakeModeration,
) {
    private val store = ViewModelStore()

    val viewModel: ModerationViewModel by lazy {
        val factory = viewModelFactory { addInitializer(ModerationViewModel::class) { ModerationViewModel(accounts, moderation) } }
        ViewModelProvider.create(store, factory)[ModerationViewModel::class]
    }

    val state: ModerationUiState get() = viewModel.state.value

    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    fun send(event: ModerationEvent) {
        viewModel.onEvent(event)
        settle()
    }

    fun leave() = store.clear()
}

/** Runs [block] on the panel for the creator, opened and settled, unless [profile] says otherwise. */
internal fun runModerationTest(
    profile: moe.boundless.data.account.AccountProfile? = CREATOR_PROFILE,
    stored: AccountState = AccountState.SignedIn(ANN_SESSION, null),
    moderation: FakeModeration = FakeModeration(),
    block: suspend ModerationFixture.() -> Unit,
) = runSettingsScreenTest { dispatcher ->
    val accounts = FakeAccounts(stored = stored)
    if (profile != null) accounts.profileAnswer = Outcome.Success(profile)
    val fixture = ModerationFixture(dispatcher, accounts, moderation)
    try {
        accounts.restore()
        fixture.viewModel
        fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
