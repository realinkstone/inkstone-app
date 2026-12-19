package moe.boundless.feature.reader

/** What the view handing back an id clears: the one shot fields of [ReaderUiState]. Each leaves the state alone when the id is not current. */
internal object ReaderStateEdits {
    fun withoutNav(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState = if (state.navRequest?.id == id) state.copy(navRequest = null) else state

    fun withoutMessage(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState = if (state.message?.id == id) state.copy(message = null) else state

    fun withoutCommand(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState = if (state.command?.id == id) state.copy(command = null) else state

    fun withoutToast(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState = if (state.toast?.id == id) state.copy(toast = null) else state

    fun withoutArrival(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState = if (state.arrival?.id == id) state.copy(arrival = null) else state

    /** The body with the landing [id] cleared, or the same state when the landing is not that one. */
    fun withoutLanding(
        state: ReaderUiState,
        id: Long,
    ): ReaderUiState {
        val body = state.body
        val next =
            when {
                body is ReaderBody.Comic && body.book.landing?.id == id -> ReaderBody.Comic(body.book.copy(landing = null))
                body is ReaderBody.Novel && body.text.landing?.id == id -> ReaderBody.Novel(body.text.copy(landing = null))
                else -> return state
            }
        return state.copy(body = next)
    }
}
