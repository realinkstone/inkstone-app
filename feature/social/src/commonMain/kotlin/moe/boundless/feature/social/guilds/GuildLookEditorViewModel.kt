package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.CommunityRules
import moe.boundless.core.model.community.ContrastReport
import moe.boundless.core.model.community.FrameAccess
import moe.boundless.core.model.community.FrameSpec
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookIssue
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.LookRules
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.TagStyle
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.friends.SocialPhase

/** A frame in the picker and whether the guild may pick it. */
public data class FrameChoice(
    val frame: LookFrame,
    val access: FrameAccess,
)

public data class PatternChoice(
    val pattern: LookPattern,
    val access: FrameAccess,
)

public data class TagStyleChoice(
    val style: TagStyle,
    val access: FrameAccess,
)

/**
 * The guild look editor. [draft] is the look being tried, [current] the one the guild has. A locked choice can be previewed but
 * puts a fault in [issues], so it cannot be saved. [spec] is how the draft frame is drawn, [contrast] the tag pill check.
 */
public data class GuildLookEditorUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val current: Look? = null,
    val draft: Look? = null,
    val founderLevel: Int = 0,
    val canEdit: Boolean = false,
    val frames: List<FrameChoice> = emptyList(),
    val patterns: List<PatternChoice> = emptyList(),
    val tagStyles: List<TagStyleChoice> = emptyList(),
    val issues: List<LookIssue> = emptyList(),
    val contrast: ContrastReport? = null,
    val spec: FrameSpec? = null,
    val saving: Boolean = false,
    val justSaved: Boolean = false,
    val error: CommunityError? = null,
) {
    /** Changed, allowed and readable: the save button works. */
    public val canSave: Boolean get() = canEdit && !saving && draft != null && draft != current && issues.isEmpty()
}

public sealed interface GuildLookEditorEvent {
    public data object Refresh : GuildLookEditorEvent

    public data class SetPattern(
        val pattern: LookPattern,
    ) : GuildLookEditorEvent

    public data class SetC0(
        val hex: String,
    ) : GuildLookEditorEvent

    public data class SetC1(
        val hex: String,
    ) : GuildLookEditorEvent

    public data class SetFrame(
        val frame: LookFrame,
    ) : GuildLookEditorEvent

    public data class SetTagStyle(
        val style: TagStyle,
    ) : GuildLookEditorEvent

    public data object Save : GuildLookEditorEvent

    public data object Revert : GuildLookEditorEvent

    public data object DismissError : GuildLookEditorEvent
}

/** State holder of the look editor. Access and contrast are core's rules, so every UI shows the same locks. */
public class GuildLookEditorViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
) : ScreenViewModel<GuildLookEditorUiState, GuildLookEditorEvent>() {
    private val mutableState = MutableStateFlow(GuildLookEditorUiState())
    override val state: StateFlow<GuildLookEditorUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: GuildLookEditorEvent) {
        when (event) {
            GuildLookEditorEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load()
            }

            is GuildLookEditorEvent.SetPattern -> {
                edit { it.copy(pattern = event.pattern) }
            }

            is GuildLookEditorEvent.SetC0 -> {
                edit { it.copy(c0 = event.hex.trim().uppercase()) }
            }

            is GuildLookEditorEvent.SetC1 -> {
                edit { it.copy(c1 = event.hex.trim().uppercase()) }
            }

            is GuildLookEditorEvent.SetFrame -> {
                edit { it.copy(frame = event.frame) }
            }

            is GuildLookEditorEvent.SetTagStyle -> {
                edit { it.copy(tagStyle = event.style) }
            }

            GuildLookEditorEvent.Revert -> {
                mutableState.update { s -> derive(s.copy(draft = s.current, error = null)) }
            }

            GuildLookEditorEvent.Save -> {
                save()
            }

            GuildLookEditorEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun edit(change: (Look) -> Look) {
        mutableState.update { s ->
            val draft = s.draft
            if (draft == null || !s.canEdit) s else derive(s.copy(draft = change(draft), justSaved = false, error = null))
        }
    }

    private fun derive(s: GuildLookEditorUiState): GuildLookEditorUiState {
        val look = s.draft ?: return s
        val level = s.founderLevel
        return s.copy(
            frames = LookFrame.entries.map { FrameChoice(it, LookRules.frameAccess(it, level)) },
            patterns = LookPattern.entries.map { PatternChoice(it, LookRules.patternAccess(it, level)) },
            tagStyles = TagStyle.entries.map { TagStyleChoice(it, LookRules.tagStyleAccess(it, level)) },
            issues = LookRules.issues(look, level, s.current),
            contrast = if (LookRules.isHex(look.c0) && LookRules.isHex(look.c1)) LookRules.contrast(look) else null,
            spec = FrameSpec.of(look),
        )
    }

    private fun save() {
        val now = mutableState.value
        val draft = now.draft ?: return
        if (!now.canSave) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = guilds.saveLook(slug, draft)
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> derive(s.copy(saving = false, justSaved = true, current = draft))
                    is CommunityResult.Failure -> s.copy(saving = false, error = result.error)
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
                        derive(
                            now.copy(
                                phase = SocialPhase.Ready,
                                current = guild.card.look,
                                draft = guild.card.look,
                                founderLevel = guild.founderLevel,
                                canEdit = CommunityRules.can(guild.viewer, Perm.ManageInfo),
                                error = null,
                            ),
                        )
                    }

                    is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = outcome.error)
                    }
                }
            }
        }
    }
}
