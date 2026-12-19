package moe.boundless.feature.social

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.SeasonMine
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.feature.social.guilds.DataStoreSeasonSeenStore
import moe.boundless.feature.social.guilds.SeasonEndedEvent
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class MemoryStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(state.value).also {
            state.value =
                it
        }
}

class DataStoreSeasonSeenStoreTest {
    @Test
    fun `a marked season outlives the store object`() =
        runSocialTest {
            val backing = MemoryStore()
            assertNull(DataStoreSeasonSeenStore(backing).lastSeen())
            DataStoreSeasonSeenStore(backing).markSeen("2026-10")
            assertEquals("2026-10", DataStoreSeasonSeenStore(backing).lastSeen())
        }

    @Test
    fun `a dismiss is saved even when the holder is cleared at once`() =
        runSocialTest { d ->
            val seen = DataStoreSeasonSeenStore(MemoryStore())
            val boards = FakeBoards().apply { season = SeasonResult("2026-10", listOf(card()), SeasonMine(2, null, 10, 5, 0.2)) }
            val store = ViewModelStore()
            val vm = make(store) { SeasonEndedViewModel(boards, seen) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(SeasonEndedEvent.Dismiss)
            store.clear()
            d.scheduler.advanceUntilIdle()
            assertEquals("2026-10", seen.lastSeen())
        }
}
