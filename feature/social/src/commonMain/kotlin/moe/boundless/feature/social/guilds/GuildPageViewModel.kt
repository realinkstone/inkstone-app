package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.CommunityBlocks
import kotlin.time.Clock

/** How far a guild page has got. [NoGuild] is the reader's own page when they belong to none. */
public enum class GuildPhase {
    Loading,
    Ready,
    NoGuild,
    Failed,
}

/** What an action did, for a short message. */
public enum class GuildNotice {
    Joined,
    Waitlisted,
    Withdrawn,
    Left,
}

/**
 * A guild page. [status] is the door as the reader meets it (join, apply, cooldown, ban, unmet bars), always the server's view.
 * [busy] is true while a join, withdraw or leave is on its way.
 */
public data class GuildPageUiState(
    val phase: GuildPhase = GuildPhase.Loading,
    val guild: Guild? = null,
    val status: JoinStatus? = null,
    val busy: Boolean = false,
    val notice: GuildNotice? = null,
    val error: CommunityError? = null,
)

public sealed interface GuildPageEvent {
    public data object Refresh : GuildPageEvent

    public data object Join : GuildPageEvent

    public data object Withdraw : GuildPageEvent

    public data object Leave : GuildPageEvent

    public data object DismissNotice : GuildPageEvent

    public data object DismissError : GuildPageEvent
}

/**
 * State holder of a guild page. [slug] null opens the reader's own guild. A refusal that is about the door (cooldown, ban, unmet
 * bars, a waiting request) moves [GuildPageUiState.status] to that state, so the page tells it without a second request.
 */
public class GuildPageViewModel internal constructor(
    private val slug: String?,
    private val guilds: GuildsRepository,
    private val clock: Clock,
) : ScreenViewModel<GuildPageUiState, GuildPageEvent>() {
    private val mutableState = MutableStateFlow(GuildPageUiState())
    override val state: StateFlow<GuildPageUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load(quiet = false)
    }

    override fun onEvent(event: GuildPageEvent) {
        when (event) {
            GuildPageEvent.Refresh -> {
                // A guild already on screen stays while it is read again.
                mutableState.update { it.copy(phase = if (it.guild == null) GuildPhase.Loading else it.phase, error = null) }
                load(quiet = mutableState.value.guild != null)
            }

            GuildPageEvent.Join -> {
                act { target -> guilds.join(target) }
            }

            GuildPageEvent.Withdraw -> {
                act { target -> guilds.withdraw(target) }
            }

            GuildPageEvent.Leave -> {
                act { target -> guilds.leave(target) }
            }

            GuildPageEvent.DismissNotice -> {
                mutableState.update { it.copy(notice = null) }
            }

            GuildPageEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun act(call: suspend (String) -> CommunityResult<Unit>) {
        val now = mutableState.value
        val guild = now.guild ?: return
        if (now.busy) return
        val before = now.status
        val target = guild.card.slug
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = call(target)
            when (result) {
                is CommunityResult.Success -> {
                    mutableState.update { it.copy(busy = false, notice = noticeFor(before)) }
                    load(quiet = true)
                }

                is CommunityResult.Failure -> {
                    val error = result.error
                    if (error is CommunityError.Full) {
                        // A full open guild puts the reader on its waitlist, which is a success the page can show.
                        mutableState.update { it.copy(busy = false, notice = GuildNotice.Waitlisted) }
                        load(quiet = true)
                    } else {
                        val door = CommunityBlocks.statusFor(error)
                        mutableState.update { it.copy(busy = false, error = error, status = door ?: it.status) }
                    }
                }
            }
        }
    }

    private fun noticeFor(before: JoinStatus?): GuildNotice =
        when (before) {
            JoinStatus.Member -> GuildNotice.Left
            JoinStatus.Pending -> GuildNotice.Withdrawn
            else -> GuildNotice.Joined
        }

    private fun load(quiet: Boolean) {
        val mine = ++generation
        viewModelScope.launch {
            val outcome: CommunityResult<Guild?> =
                if (slug == null) {
                    guilds.mine()
                } else {
                    when (val got = guilds.guild(slug)) {
                        is CommunityResult.Success -> CommunityResult.Success(got.value)
                        is CommunityResult.Failure -> got
                    }
                }
            mutableState.update { now ->
                if (mine != generation) return@update now
                when (outcome) {
                    is CommunityResult.Success -> {
                        val guild = outcome.value
                        if (guild == null) {
                            now.copy(phase = GuildPhase.NoGuild, guild = null, status = null, error = null)
                        } else {
                            now.copy(
                                phase = GuildPhase.Ready,
                                guild = guild,
                                status = JoinStatus.of(guild, clock.now().toEpochMilliseconds()),
                                error = if (quiet) now.error else null,
                            )
                        }
                    }

                    is CommunityResult.Failure -> {
                        if (quiet &&
                            now.guild != null
                        ) {
                            now.copy(error = outcome.error)
                        } else {
                            now.copy(phase = GuildPhase.Failed, error = outcome.error)
                        }
                    }
                }
            }
        }
    }
}
