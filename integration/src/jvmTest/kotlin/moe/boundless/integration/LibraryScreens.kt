package moe.boundless.integration

import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryUiState

/** Scrolls the Library to its end the way a grid near its end does, one page after another, and returns the state with every card. */
internal suspend fun Screen<LibraryUiState, LibraryEvent>.loadEverything(expected: Int): LibraryUiState {
    await("the first page") { it.cards.isNotEmpty() }
    while (state.paging.hasMore) {
        val held = state.cards.size
        send(LibraryEvent.LoadMore)
        await("the next page") { it.cards.size > held || !it.paging.hasMore }
    }
    return await("all $expected cards") { it.cards.size == expected && !it.paging.hasMore && !it.paging.isLoadingMore }
}
