package moe.boundless.feature.series.metadata

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.metadata.SeriesMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val RECORD =
    SeriesMetadata(
        id = 3,
        title = "Solo Leveling",
        nativeTitle = null,
        alternateTitles = emptyList(),
        type = "Manhwa",
        status = "Completed",
        originalLanguage = "KO",
        contentRating = null,
        synopsis = null,
        startDate = null,
        endDate = null,
        totalChapters = 200,
        totalVolumes = null,
        licensedInEnglish = null,
        publishers = emptyList(),
        tags = emptyList(),
        scores = emptyList(),
        popularityRank = null,
        authors = emptyList(),
        artists = emptyList(),
        links = emptyList(),
        url = null,
    )

private class FakeMetadata(
    var answer: Outcome<SeriesMetadata?> = Outcome.Success(RECORD),
) : MetadataRepository {
    val asked = mutableListOf<Pair<List<String>, Boolean>>()

    override suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        asked += titles to novel
        return answer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MetadataViewModelTest {
    private fun run(
        fake: FakeMetadata = FakeMetadata(),
        block: suspend (MetadataViewModel, FakeMetadata, () -> Unit) -> Unit,
    ) {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val store = ViewModelStore()
                val model = MetadataViewModel(fake)
                // The view model's scope needs a store to live in; keeping a reference is enough for these tests.
                block(model, fake) { dispatcher.scheduler.advanceUntilIdle() }
                store.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a lookup fills the card and marks the search as done`() =
        run { model, fake, settle ->
            model.onEvent(MetadataEvent.Load(listOf("Solo Leveling"), novel = false))
            assertTrue(model.state.value.isLoading)
            settle()

            assertEquals(RECORD, model.state.value.record)
            assertTrue(model.state.value.searched)
            assertFalse(model.state.value.isLoading)
            assertEquals(listOf(listOf("Solo Leveling") to false), fake.asked)
        }

    @Test
    fun `a title no database knows leaves the card empty`() =
        run(FakeMetadata(Outcome.Success(null))) { model, _, settle ->
            model.onEvent(MetadataEvent.Load(listOf("Obscure"), novel = true))
            settle()

            assertNull(model.state.value.record)
            assertTrue(model.state.value.searched)
            assertNull(model.state.value.error)
        }

    @Test
    fun `asking again for the same names does nothing`() =
        run { model, fake, settle ->
            val load = MetadataEvent.Load(listOf("Solo Leveling"), novel = false)
            model.onEvent(load)
            settle()
            model.onEvent(load)
            settle()

            assertEquals(1, fake.asked.size)
        }

    @Test
    fun `a failure says why and a retry asks again`() =
        run(FakeMetadata(Outcome.Failure(AppError.Network("x")))) { model, fake, settle ->
            model.onEvent(MetadataEvent.Load(listOf("A"), novel = false))
            settle()
            assertEquals("Could not reach the databases. Check your connection.", model.state.value.error)
            assertFalse(model.state.value.searched)

            fake.answer = Outcome.Success(RECORD)
            model.onEvent(MetadataEvent.Retry)
            settle()

            assertNull(model.state.value.error)
            assertEquals(RECORD, model.state.value.record)
            assertEquals(2, fake.asked.size)
        }

    @Test
    fun `spoiler tags are shown only when asked for`() =
        run { model, _, _ ->
            assertFalse(model.state.value.showSpoilers)
            model.onEvent(MetadataEvent.ToggleSpoilers)
            assertTrue(model.state.value.showSpoilers)
        }
}
