package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.CommunityBlocks
import kotlin.time.Clock

/** Where the apply sheet is. */
public enum class ApplyPhase {
    Loading,
    Editing,
    Sending,
    Sent,
    Failed,
}

/**
 * The apply sheet. [question] is the guild's, or null when it asks none. [blocked] is set when the door is shut for this reader
 * (cooldown, ban, unmet bars, a request already waiting), in which case the sheet shows that instead of the field.
 * [answerFiltered] is true when the server's text filter refused the answer; [answerMissing] when a question needs one.
 */
public data class ApplySheetUiState(
    val phase: ApplyPhase = ApplyPhase.Loading,
    val guildName: String = "",
    val question: String? = null,
    val answer: String = "",
    val blocked: JoinStatus? = null,
    val answerFiltered: Boolean = false,
    val answerMissing: Boolean = false,
    val error: CommunityError? = null,
) {
    /** Whether the send button works. */
    public val canSend: Boolean get() = phase == ApplyPhase.Editing && blocked == null
}

public sealed interface ApplySheetEvent {
    public data class SetAnswer(
        val text: String,
    ) : ApplySheetEvent

    public data object Submit : ApplySheetEvent

    public data object Retry : ApplySheetEvent

    public data object DismissError : ApplySheetEvent
}

/** State holder of the apply sheet. It reads the guild first so it knows the question and whether the door is open. */
public class ApplySheetViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
    private val clock: Clock,
) : ScreenViewModel<ApplySheetUiState, ApplySheetEvent>() {
    private val mutableState = MutableStateFlow(ApplySheetUiState())
    override val state: StateFlow<ApplySheetUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    override fun onEvent(event: ApplySheetEvent) {
        when (event) {
            is ApplySheetEvent.SetAnswer -> {
                mutableState.update { it.copy(answer = event.text, answerFiltered = false, answerMissing = false) }
            }

            ApplySheetEvent.Submit -> {
                submit()
            }

            ApplySheetEvent.Retry -> {
                mutableState.update { it.copy(phase = ApplyPhase.Loading, error = null) }
                load()
            }

            ApplySheetEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun submit() {
        val now = mutableState.value
        if (!now.canSend) return
        val text = now.answer.trim()
        if (now.question != null && text.isEmpty()) {
            mutableState.update { it.copy(answerMissing = true) }
            return
        }
        mutableState.update { it.copy(phase = ApplyPhase.Sending, error = null) }
        viewModelScope.launch {
            val result = guilds.apply(slug, text.ifEmpty { null })
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> {
                        s.copy(phase = ApplyPhase.Sent)
                    }

                    is CommunityResult.Failure -> {
                        val error = result.error
                        s.copy(
                            phase = ApplyPhase.Editing,
                            error = error,
                            answerFiltered = error is CommunityError.Filtered,
                            blocked = CommunityBlocks.statusFor(error) ?: s.blocked,
                        )
                    }
                }
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val outcome = guilds.guild(slug)
            mutableState.update { s ->
                when (outcome) {
                    is CommunityResult.Success -> {
                        val guild = outcome.value
                        val door = JoinStatus.of(guild, clock.now().toEpochMilliseconds())
                        s.copy(
                            phase = ApplyPhase.Editing,
                            guildName = guild.card.name,
                            question = guild.question,
                            blocked = door.takeUnless { it == JoinStatus.CanApply || it is JoinStatus.CanJoin },
                            error = null,
                        )
                    }

                    is CommunityResult.Failure -> {
                        s.copy(phase = ApplyPhase.Failed, error = outcome.error)
                    }
                }
            }
        }
    }
}
