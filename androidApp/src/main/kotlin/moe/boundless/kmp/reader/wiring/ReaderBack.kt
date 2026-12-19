package moe.boundless.kmp.reader.wiring

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState

/** What the back gesture does in the reader: it closes what is in front first, and the reader last. */
internal object ReaderBack {
    /** The event for a back press on [state]: the offer is declined, any other sheet is closed, and with none open the reader closes. */
    fun eventFor(state: ReaderUiState): ReaderEvent =
        when (state.sheet) {
            null -> ReaderEvent.Close
            ReaderSheet.SelectionOffer -> ReaderEvent.DeclineSelectionOffer
            else -> ReaderEvent.CloseSheet
        }
}
