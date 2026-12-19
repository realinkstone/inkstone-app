package moe.boundless.data.sources

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.SavedRepo

/** The repositories the reader has added, kept on the device. */
public interface SavedRepoRepository {
    /** Every saved repository, oldest first, re-emitted whenever the list changes. */
    public val repos: Flow<List<SavedRepo>>

    /** Saves [repo], replacing any saved repository with the same URL. */
    public suspend fun save(repo: SavedRepo)

    public suspend fun remove(url: String)
}
