package moe.boundless.data.sources

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SavedRepo
import kotlin.time.Clock

internal class SqlDelightSavedRepoRepository(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock = Clock.System,
) : SavedRepoRepository {
    private val queries = database.savedRepoEntityQueries

    override val repos: Flow<List<SavedRepo>> =
        queries
            .selectAll()
            .asFlow()
            .mapToList(dispatchers.io)
            .map { rows -> rows.map { SavedRepo(url = it.url, name = it.name) } }

    override suspend fun save(repo: SavedRepo) {
        withContext(dispatchers.io) {
            queries.upsert(url = repo.url, name = repo.name, addedAtEpochMillis = clock.now().toEpochMilliseconds())
        }
    }

    override suspend fun remove(url: String) {
        withContext(dispatchers.io) { queries.deleteByUrl(url) }
    }
}
