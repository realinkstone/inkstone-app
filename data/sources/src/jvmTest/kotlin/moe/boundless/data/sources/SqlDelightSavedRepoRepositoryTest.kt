package moe.boundless.data.sources

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SavedRepo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

class SqlDelightSavedRepoRepositoryTest {
    private class TickingClock : Clock {
        private var millis = 1_000L

        override fun now(): Instant = Instant.fromEpochMilliseconds(millis.also { millis += 1_000 })
    }

    private fun TestScope.repository(): SqlDelightSavedRepoRepository {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers =
            object : DispatcherProvider {
                override val io = dispatcher
                override val default = dispatcher
                override val main = dispatcher
            }
        return SqlDelightSavedRepoRepository(BoundlessDatabase(createInMemoryDriver()), dispatchers, TickingClock())
    }

    private val first = SavedRepo(url = "https://a.example/repo", name = "a.example")
    private val second = SavedRepo(url = "https://b.example/repo", name = "b.example")

    @Test
    fun `starts empty`() =
        runTest {
            repository().repos.test { assertEquals(emptyList(), awaitItem()) }
        }

    @Test
    fun `saved repos come back oldest first`() =
        runTest {
            val repository = repository()
            repository.save(second)
            repository.save(first)

            repository.repos.test { assertEquals(listOf(second, first), awaitItem()) }
        }

    @Test
    fun `saving the same url replaces the row and moves it to the end`() =
        runTest {
            val repository = repository()
            repository.save(first)
            repository.save(second)
            repository.save(first.copy(name = "renamed"))

            repository.repos.test { assertEquals(listOf(second, first.copy(name = "renamed")), awaitItem()) }
        }

    @Test
    fun `remove deletes by url and observers see it`() =
        runTest {
            val repository = repository()
            repository.save(first)
            repository.save(second)

            repository.repos.test {
                assertEquals(listOf(first, second), awaitItem())
                repository.remove(first.url)
                assertEquals(listOf(second), awaitItem())
            }
        }
}
