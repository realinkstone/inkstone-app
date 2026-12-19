package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel

/**
 * The two answers to the one time selection offer the novel controller opens on a first long tap (ported from
 * `_offerTextSelection`, design 11.7). Turn On switches Show Actions On Long Tap on and closes the offer; Not Now only closes it.
 * `markSelectionOffered` was written when the offer was shown, so a Not Now is final. Both do nothing unless the offer is the
 * sheet in front, so a stale answer cannot close another sheet or switch the setting on by itself. Used on the lane only.
 */
internal class SelectionOfferAnswers(
    private val host: ReaderHost,
) {
    suspend fun accept() {
        if (!close()) return
        // DataStore throws when the disk refuses a write, and a detached coroutine that throws ends the process.
        runDetached(onFailure = { host.message(ReadingSettingsViewModel.WRITE_FAILED, isError = true) }) {
            host.services.preferences.updateNovels { it.copy(showActionsOnLongTap = true) }
        }
    }

    fun decline() {
        close()
    }

    // Whether the offer was in front and has been closed.
    private fun close(): Boolean {
        if (host.current.sheet != ReaderSheet.SelectionOffer) return false
        host.update { it.copy(sheet = null) }
        return true
    }
}
