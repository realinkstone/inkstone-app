package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.CommunityRules
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankDraft
import moe.boundless.core.model.community.RankIssue
import moe.boundless.core.model.community.ViewerState
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.friends.SocialPhase

/**
 * The ranks editor. [drafts] are in position order; [editable] says per draft whether the reader outranks it (a rank at or above
 * their own is shown and never changed). [grantable] is the rights the reader may hand out. [issues] are what the editor sees
 * wrong before it asks; [showIssues] turns on after a save is tried.
 */
public data class RanksEditorUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val drafts: List<RankDraft> = emptyList(),
    val saved: List<Rank> = emptyList(),
    val editable: List<Boolean> = emptyList(),
    val viewer: ViewerState? = null,
    val grantable: List<Perm> = emptyList(),
    val issues: List<RankIssue> = emptyList(),
    val showIssues: Boolean = false,
    val saving: Boolean = false,
    val justSaved: Boolean = false,
    val error: CommunityError? = null,
) {
    /** Whether the drafts differ from what the server has. */
    public val dirty: Boolean get() = drafts != saved.map { RankDraft(it.id, it.name, it.position, it.color, it.perms) }

    /** Whether the reader may edit ranks at all. */
    public val canEdit: Boolean get() = viewer?.let { CommunityRules.can(it, Perm.ManageRanks) } == true
}

public sealed interface RanksEditorEvent {
    public data object Refresh : RanksEditorEvent

    public data object Add : RanksEditorEvent

    public data class Rename(
        val index: Int,
        val name: String,
    ) : RanksEditorEvent

    public data class SetColor(
        val index: Int,
        val color: String?,
    ) : RanksEditorEvent

    public data class TogglePerm(
        val index: Int,
        val perm: Perm,
    ) : RanksEditorEvent

    /** Moves a rank up (-1) or down (1) by swapping positions with its neighbour. */
    public data class Move(
        val index: Int,
        val delta: Int,
    ) : RanksEditorEvent

    public data class Remove(
        val index: Int,
    ) : RanksEditorEvent

    public data object Save : RanksEditorEvent

    public data object Discard : RanksEditorEvent

    public data object DismissError : RanksEditorEvent
}

/** State holder of the ranks editor. The rules of who may grant what are core's; the server checks them again. */
public class RanksEditorViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
) : ScreenViewModel<RanksEditorUiState, RanksEditorEvent>() {
    private val mutableState = MutableStateFlow(RanksEditorUiState())
    override val state: StateFlow<RanksEditorUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: RanksEditorEvent) {
        when (event) {
            RanksEditorEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load()
            }

            RanksEditorEvent.Add -> {
                edit { list, s ->
                    if (!s.canEdit) return@edit list
                    list + RankDraft(null, "", (list.maxOfOrNull { it.position } ?: 0) + 1, null, emptySet())
                }
            }

            is RanksEditorEvent.Rename -> {
                editAt(event.index) { it.copy(name = event.name) }
            }

            is RanksEditorEvent.SetColor -> {
                editAt(event.index) { it.copy(color = event.color) }
            }

            is RanksEditorEvent.TogglePerm -> {
                editAt(event.index) { d ->
                    if (event.perm !in
                        mutableState.value.grantable
                    ) {
                        d
                    } else {
                        d.copy(
                            perms =
                                if (event.perm in
                                    d.perms
                                ) {
                                    d.perms - event.perm
                                } else {
                                    d.perms + event.perm
                                },
                        )
                    }
                }
            }

            is RanksEditorEvent.Move -> {
                move(event.index, event.delta)
            }

            is RanksEditorEvent.Remove -> {
                edit { list, s ->
                    if (s.editable.getOrNull(event.index) == true) list.filterIndexed { i, _ -> i != event.index } else list
                }
            }

            RanksEditorEvent.Save -> {
                save()
            }

            RanksEditorEvent.Discard -> {
                mutableState.update { s -> recompute(s.copy(drafts = s.saved.toDrafts(), showIssues = false, error = null)) }
            }

            RanksEditorEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun editAt(
        index: Int,
        change: (RankDraft) -> RankDraft,
    ) {
        edit { list, s ->
            if (s.editable.getOrNull(index) != true) list else list.mapIndexed { i, d -> if (i == index) change(d) else d }
        }
    }

    private fun move(
        index: Int,
        delta: Int,
    ) {
        edit { list, s ->
            val other = index + delta
            val ok = s.editable.getOrNull(index) == true && s.editable.getOrNull(other) == true
            if (!ok || delta == 0) {
                list
            } else {
                val a = list[index]
                val b = list[other]
                list.mapIndexed { i, d ->
                    when (i) {
                        index -> a.copy(position = b.position)
                        other -> b.copy(position = a.position)
                        else -> d
                    }
                }
            }
        }
    }

    private fun edit(change: (List<RankDraft>, RanksEditorUiState) -> List<RankDraft>) {
        mutableState.update { s ->
            val next = change(s.drafts, s).sortedBy { it.position }
            if (next == s.drafts) s else recompute(s.copy(drafts = next, justSaved = false))
        }
    }

    private fun recompute(s: RanksEditorUiState): RanksEditorUiState {
        val viewer = s.viewer
        val rank = viewer?.rank
        val canEdit = viewer != null && CommunityRules.can(viewer, Perm.ManageRanks)
        val editable = s.drafts.map { canEdit && rank != null && CommunityRules.outranks(rank, it.position) }
        // Ranks at or above the reader's own are never sent changed, so they are not judged.
        val judged = s.drafts.indices.filter { editable[it] }
        val raw = if (viewer == null) emptyList() else CommunityRules.rankIssues(viewer, judged.map { s.drafts[it] })
        // A perm the rank already holds on the server is not the reader's to answer for: only the ones added here are judged.
        val added = raw.mapNotNull { onlyAdded(it, s, judged) }
        return s.copy(editable = editable, issues = added.map { it.remap(judged) })
    }

    private fun onlyAdded(
        issue: RankIssue,
        s: RanksEditorUiState,
        judged: List<Int>,
    ): RankIssue? {
        if (issue !is RankIssue.PermNotHeld) return issue
        val id = s.drafts[judged[issue.index]].id
        val before =
            s.saved
                .firstOrNull { it.id == id }
                ?.perms
                .orEmpty()
        val fresh = issue.perms - before
        return if (fresh.isEmpty()) null else issue.copy(perms = fresh)
    }

    private fun RankIssue.remap(map: List<Int>): RankIssue =
        when (this) {
            is RankIssue.BlankName -> copy(index = map[index])
            is RankIssue.PermNotHeld -> copy(index = map[index])
            is RankIssue.BadColour -> copy(index = map[index])
            is RankIssue.DuplicatePosition -> this
        }

    private fun List<Rank>.toDrafts() = sortedBy { it.position }.map { RankDraft(it.id, it.name, it.position, it.color, it.perms) }

    private fun save() {
        val now = mutableState.value
        val viewer = now.viewer ?: return
        if (now.saving || !now.canEdit) return
        if (now.issues.isNotEmpty()) {
            mutableState.update { it.copy(showIssues = true) }
            return
        }
        mutableState.update { it.copy(saving = true, error = null, showIssues = false) }
        viewModelScope.launch {
            val result = guilds.saveRanks(slug, now.drafts)
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> {
                        recompute(
                            s.copy(
                                saving = false,
                                justSaved = true,
                                saved = result.value,
                                drafts = result.value.toDrafts(),
                                viewer = viewer,
                            ),
                        )
                    }

                    is CommunityResult.Failure -> {
                        s.copy(saving = false, error = result.error)
                    }
                }
            }
        }
    }

    private fun load() {
        val mine = ++generation
        viewModelScope.launch {
            val guild = guilds.guild(slug)
            val ranks = if (guild is CommunityResult.Success) guilds.ranks(slug) else null
            mutableState.update { now ->
                if (mine != generation) return@update now
                when {
                    guild is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = guild.error)
                    }

                    ranks is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = ranks.error)
                    }

                    else -> {
                        val viewer = (guild as CommunityResult.Success).value.viewer
                        val list = (ranks as CommunityResult.Success).value
                        recompute(
                            now.copy(
                                phase = SocialPhase.Ready,
                                viewer = viewer,
                                saved = list,
                                drafts = list.toDrafts(),
                                grantable = CommunityRules.grantable(viewer).toList(),
                                error = null,
                            ),
                        )
                    }
                }
            }
        }
    }
}
