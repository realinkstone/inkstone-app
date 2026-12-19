package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.SavedRepo
import moe.boundless.data.sources.SavedRepoRepository

/** An in-memory [SavedRepoRepository], oldest first, replacing a repository saved again under the same address. */
public class FakeSavedRepoRepository(
    initial: List<SavedRepo> = emptyList(),
) : SavedRepoRepository {
    private val stored = MutableStateFlow(initial)
    override val repos: Flow<List<SavedRepo>> = stored

    override suspend fun save(repo: SavedRepo) {
        stored.value = stored.value.filterNot { it.url == repo.url } + repo
    }

    override suspend fun remove(url: String) {
        stored.value = stored.value.filterNot { it.url == url }
    }
}
