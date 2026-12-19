package moe.boundless.feature.library.duplicates

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.duplicates.DuplicateCandidate
import moe.boundless.core.model.library.duplicates.DuplicateGroup
import moe.boundless.core.model.library.duplicates.DuplicateMergeRequest
import moe.boundless.core.model.library.duplicates.findDuplicateGroups
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.data.library.DuplicateMerger
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * State holder of the Merge Duplicates page: it compares the saved titles as it opens, lists each book held more than once with the
 * title that will be kept, lets the reader turn a group or a single title off, merges the rest, and puts the newest merge back.
 */
public class MergeDuplicatesViewModel internal constructor(
    private val merger: DuplicateMerger,
    private val pages: LibraryPages,
    private val installed: InstalledSourceRepository,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<MergeDuplicatesUiState, MergeDuplicatesEvent>() {
    private val mutableState = MutableStateFlow(MergeDuplicatesUiState())
    override val state: StateFlow<MergeDuplicatesUiState> = mutableState.asStateFlow()

    private var job: Job? = null

    init {
        scan()
    }

    override fun onEvent(event: MergeDuplicatesEvent) {
        when (event) {
            MergeDuplicatesEvent.Merge -> {
                merge()
            }

            MergeDuplicatesEvent.Undo -> {
                undo()
            }

            MergeDuplicatesEvent.Rescan -> {
                scan()
            }

            is MergeDuplicatesEvent.ToggleGroup -> {
                change { groups -> groups.map { if (it.key == event.key) it.copy(included = !it.included) else it } }
            }

            is MergeDuplicatesEvent.ToggleTitle -> {
                change { groups ->
                    groups.map { group ->
                        group.copy(others = group.others.map { if (it.key == event.key) it.copy(included = !it.included) else it })
                    }
                }
            }

            is MergeDuplicatesEvent.SetAll -> {
                change { groups -> groups.map { it.copy(included = event.included) } }
            }
        }
    }

    private fun change(edit: (List<MergeDuplicateGroup>) -> List<MergeDuplicateGroup>) {
        mutableState.update { if (it.isBusy) it else it.copy(groups = edit(it.groups), merged = null, restored = null) }
    }

    private fun scan() {
        if (mutableState.value.phase == MergeDuplicatesPhase.Merging) return
        job?.cancel()
        job = viewModelScope.launch { refresh() }
    }

    // Compares the library and lists the groups. The reader's switches start all on, as a fresh comparison is a fresh question.
    private suspend fun refresh() {
        mutableState.update { it.copy(phase = MergeDuplicatesPhase.Scanning, error = null) }
        val ids = installed.installed.first().mapTo(HashSet()) { it.id }
        val found =
            when (val read = merger.candidates(ids)) {
                is Outcome.Failure -> return fail(read.error.message)
                is Outcome.Success -> withContext(dispatchers.default) { findDuplicateGroups(read.value) }
            }
        val rows = rowsOf(found)
        val last = (merger.lastMerge() as? Outcome.Success)?.value
        mutableState.update {
            it.copy(phase = MergeDuplicatesPhase.Ready, groups = found.map { group -> group.toState(rows) }, undoable = last)
        }
    }

    // The covers and read counts live on the Library rows; a failed read only leaves the covers out.
    private suspend fun rowsOf(groups: List<DuplicateGroup>): Map<String, LibraryRow> {
        if (groups.isEmpty()) return emptyMap()
        return when (val read = pages.rows(groups.flatMap { group -> group.all.map { it.series } })) {
            is Outcome.Success -> read.value.associateBy { it.key }
            is Outcome.Failure -> emptyMap()
        }
    }

    private fun merge() {
        val current = mutableState.value
        if (current.isBusy) return
        val requests =
            current.groups.filter { it.included }.mapNotNull { group ->
                val keeper = seriesOfLibraryKey(group.key) ?: return@mapNotNull null
                val losers = group.others.filter { it.included }.mapNotNull { seriesOfLibraryKey(it.key) }
                if (losers.isEmpty()) null else DuplicateMergeRequest(keeper, losers)
            }
        if (requests.isEmpty()) return
        mutableState.update { it.copy(phase = MergeDuplicatesPhase.Merging, merged = null, restored = null, error = null) }
        job?.cancel()
        job =
            viewModelScope.launch {
                when (val done = merger.merge(requests)) {
                    is Outcome.Failure -> {
                        fail(done.error.message)
                    }

                    is Outcome.Success -> {
                        refresh()
                        mutableState.update { it.copy(merged = done.value) }
                    }
                }
            }
    }

    private fun undo() {
        val current = mutableState.value
        if (current.isBusy || current.undoable == null) return
        mutableState.update { it.copy(phase = MergeDuplicatesPhase.Merging, merged = null, restored = null, error = null) }
        job?.cancel()
        job =
            viewModelScope.launch {
                when (val done = merger.undo()) {
                    is Outcome.Failure -> {
                        fail(done.error.message)
                    }

                    is Outcome.Success -> {
                        refresh()
                        mutableState.update { it.copy(restored = done.value) }
                    }
                }
            }
    }

    private fun fail(message: String?) {
        mutableState.update { it.copy(phase = MergeDuplicatesPhase.Failed, error = message) }
    }

    private fun DuplicateGroup.toState(rows: Map<String, LibraryRow>): MergeDuplicateGroup =
        MergeDuplicateGroup(
            keeper = keeper.toTitle(rows),
            others = others.map { it.toTitle(rows) },
            included = true,
        )

    private fun DuplicateCandidate.toTitle(rows: Map<String, LibraryRow>): MergeDuplicateTitle {
        val row = rows[key]
        return MergeDuplicateTitle(
            key = key,
            title = title,
            sourceLabel = sourceLabel,
            coverUrl = row?.coverUrl,
            coverHeaders = row?.coverHeaders,
            readCount = row?.readCount ?: weight.reads,
            local = local,
            included = true,
        )
    }
}
