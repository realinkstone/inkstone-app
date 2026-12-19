package moe.boundless.feature.tracking.screen

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.tracking.TrackingService
import moe.boundless.feature.tracking.Rig
import moe.boundless.feature.tracking.SERIES
import moe.boundless.feature.tracking.chapters
import kotlin.test.Test
import kotlin.test.assertEquals

/** A novel's card lists the novels a tracker finds first, and a comic's lists them last. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackCardNovelTest {
    // The service as the app has it, but a search that finds a manga, a novel and a title with no format.
    private class FindsBoth(
        private val inner: TrackingService,
    ) : TrackingService by inner {
        override suspend fun search(
            tracker: TrackerId,
            query: String,
        ): Outcome<List<TrackSearchResult>> =
            Outcome.Success(
                listOf(
                    TrackSearchResult(tracker, "1", "Overlord", format = "Manga"),
                    TrackSearchResult(tracker, "2", "Overlord", format = "Novel"),
                    TrackSearchResult(tracker, "3", "Overlord side story"),
                    TrackSearchResult(tracker, "4", "Overlord 2", format = "Light Novel"),
                ),
            )
    }

    private fun cardTest(block: suspend TestScope.(TrackCardViewModel, kotlinx.coroutines.test.TestDispatcher) -> Unit) =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val rig = Rig(this)
                rig.connect()
                rig.service.load()
                block(TrackCardViewModel(SERIES, FindsBoth(rig.service), TestDispatcherProvider(dispatcher)), dispatcher)
            } finally {
                Dispatchers.resetMain()
            }
        }

    private fun TrackCardViewModel.searchedIds(): List<String> =
        state.value.search!!
            .results
            .map { it.remoteId }

    @Test
    fun `a novel title finds the novels first`() =
        cardTest { vm, _ ->
            advanceUntilIdle()
            vm.onEvent(TrackCardEvent.Chapters(chapters(read = 0), 30, novel = true))
            vm.onEvent(TrackCardEvent.OpenSearch(TrackerId.MyAnimeList, "overlord"))
            advanceUntilIdle()
            assertEquals(listOf("2", "4", "1", "3"), vm.searchedIds())
        }

    @Test
    fun `a comic title keeps the novels last`() =
        cardTest { vm, _ ->
            advanceUntilIdle()
            vm.onEvent(TrackCardEvent.Chapters(chapters(read = 0), 30))
            vm.onEvent(TrackCardEvent.OpenSearch(TrackerId.MyAnimeList, "overlord"))
            advanceUntilIdle()
            assertEquals(listOf("1", "3", "2", "4"), vm.searchedIds())
        }
}
