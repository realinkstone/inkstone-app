package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.Bars
import moe.boundless.core.model.community.CommunityRules
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Perm
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.friends.SocialPhase

/**
 * The guild settings page. [draft] is what the form shows and [saved] what the server has. A private mode (invite only or closed)
 * is never listed, so [GuildSettingsUiState.draft] drops the listing with it. [filteredField] names the input the text filter
 * refused, when the server did.
 */
public data class GuildSettingsUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val guild: Guild? = null,
    val draft: GuildSettingsDraft? = null,
    val saved: GuildSettingsDraft? = null,
    val saving: Boolean = false,
    val justSaved: Boolean = false,
    val filteredField: String? = null,
    val invite: InviteLink? = null,
    val busy: Boolean = false,
    val transferred: Boolean = false,
    val error: CommunityError? = null,
) {
    public val dirty: Boolean get() = draft != null && draft != saved

    /** Mode, bars, text and look need manage_info. */
    public val canEdit: Boolean get() = guild?.viewer?.let { CommunityRules.can(it, Perm.ManageInfo) } == true

    public val canInvite: Boolean get() = guild?.viewer?.let { CommunityRules.can(it, Perm.Invite) } == true

    public val canTransfer: Boolean get() = guild?.viewer?.let { CommunityRules.canTransfer(it) } == true

    /** Whether the listing switch can be turned on: only for open and request guilds. */
    public val canList: Boolean get() = draft?.mode?.canBeListed == true
}

public sealed interface GuildSettingsEvent {
    public data object Refresh : GuildSettingsEvent

    public data class SetMode(
        val mode: JoinMode,
    ) : GuildSettingsEvent

    public data class SetQuestion(
        val text: String?,
    ) : GuildSettingsEvent

    /** A null [days] or count removes the bar. */
    public data class SetBar(
        val kind: BarKind,
        val value: Int?,
    ) : GuildSettingsEvent

    public data class SetRoleplay(
        val on: Boolean,
    ) : GuildSettingsEvent

    public data class SetListed(
        val on: Boolean,
    ) : GuildSettingsEvent

    public data class SetLanguage(
        val language: String?,
    ) : GuildSettingsEvent

    public data class SetDescription(
        val text: String,
    ) : GuildSettingsEvent

    public data object Save : GuildSettingsEvent

    public data object Revert : GuildSettingsEvent

    public data class CreateInvite(
        val expires: InviteExpiry,
        val uses: Int,
    ) : GuildSettingsEvent

    public data object RevokeInvites : GuildSettingsEvent

    public data class Transfer(
        val username: String,
    ) : GuildSettingsEvent

    public data object DismissError : GuildSettingsEvent
}

/** State holder of the guild settings page: mode, question, bars, text, the invite link and the hand over. */
public class GuildSettingsViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
) : ScreenViewModel<GuildSettingsUiState, GuildSettingsEvent>() {
    private val mutableState = MutableStateFlow(GuildSettingsUiState())
    override val state: StateFlow<GuildSettingsUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: GuildSettingsEvent) {
        when (event) {
            GuildSettingsEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load()
            }

            is GuildSettingsEvent.SetMode -> {
                edit { it.copy(mode = event.mode, listed = it.listed && event.mode.canBeListed) }
            }

            is GuildSettingsEvent.SetQuestion -> {
                edit { it.copy(question = event.text?.takeIf(String::isNotBlank)) }
            }

            is GuildSettingsEvent.SetBar -> {
                edit { d ->
                    val value = event.value?.takeIf { it > 0 }
                    d.copy(
                        bars =
                            when (event.kind) {
                                BarKind.AccountDays -> d.bars.copy(accountDays = value)
                                BarKind.Chapters -> d.bars.copy(chapters = value)
                                BarKind.StreakDays -> d.bars.copy(streakDays = value)
                            },
                    )
                }
            }

            is GuildSettingsEvent.SetRoleplay -> {
                edit { it.copy(roleplay = event.on) }
            }

            is GuildSettingsEvent.SetListed -> {
                edit { it.copy(listed = event.on && it.mode.canBeListed) }
            }

            is GuildSettingsEvent.SetLanguage -> {
                edit { it.copy(language = event.language?.takeIf(String::isNotBlank)) }
            }

            is GuildSettingsEvent.SetDescription -> {
                edit { it.copy(description = event.text) }
            }

            GuildSettingsEvent.Save -> {
                save()
            }

            GuildSettingsEvent.Revert -> {
                mutableState.update { it.copy(draft = it.saved, filteredField = null, error = null) }
            }

            is GuildSettingsEvent.CreateInvite -> {
                if (!mutableState.value.canInvite) return
                perform({ guilds.createInvite(slug, event.expires, event.uses) }) { s, link -> s.copy(invite = link) }
            }

            GuildSettingsEvent.RevokeInvites -> {
                if (!mutableState.value.canEdit) return
                perform({ guilds.revokeInvites(slug) }) { s, _ -> s.copy(invite = null) }
            }

            is GuildSettingsEvent.Transfer -> {
                if (!mutableState.value.canTransfer) return
                perform({ guilds.transfer(slug, event.username) }) { s, _ -> s.copy(transferred = true) }
            }

            GuildSettingsEvent.DismissError -> {
                mutableState.update { it.copy(error = null, filteredField = null) }
            }
        }
    }

    private fun edit(change: (GuildSettingsDraft) -> GuildSettingsDraft) {
        mutableState.update { s ->
            val draft = s.draft
            if (draft == null || !s.canEdit) s else s.copy(draft = change(draft), justSaved = false, filteredField = null)
        }
    }

    private fun <T> perform(
        call: suspend () -> CommunityResult<T>,
        apply: (GuildSettingsUiState, T) -> GuildSettingsUiState,
    ) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> apply(s.copy(busy = false), result.value)
                    is CommunityResult.Failure -> s.copy(busy = false, error = result.error)
                }
            }
        }
    }

    private fun save() {
        val now = mutableState.value
        val draft = now.draft ?: return
        if (now.saving || !now.dirty || !now.canEdit) return
        mutableState.update { it.copy(saving = true, error = null, filteredField = null) }
        viewModelScope.launch {
            val result = guilds.saveSettings(slug, draft)
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> {
                        s.copy(saving = false, saved = draft, justSaved = true)
                    }

                    is CommunityResult.Failure -> {
                        val error = result.error
                        s.copy(saving = false, error = error, filteredField = (error as? CommunityError.Filtered)?.field)
                    }
                }
            }
        }
    }

    private fun load() {
        val mine = ++generation
        viewModelScope.launch {
            val outcome = guilds.guild(slug)
            mutableState.update { now ->
                if (mine != generation) return@update now
                when (outcome) {
                    is CommunityResult.Success -> {
                        val guild = outcome.value
                        val draft = guild.toDraft()
                        now.copy(phase = SocialPhase.Ready, guild = guild, draft = draft, saved = draft, error = null)
                    }

                    is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = outcome.error)
                    }
                }
            }
        }
    }

    private fun Guild.toDraft() =
        GuildSettingsDraft(
            mode = card.mode,
            question = question,
            bars = Bars(bars.accountDays, bars.chapters, bars.streakDays),
            roleplay = card.roleplay,
            listed = card.listed,
            language = card.language,
            description = description,
        )
}
