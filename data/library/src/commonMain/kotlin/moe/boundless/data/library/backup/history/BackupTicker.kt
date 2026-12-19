package moe.boundless.data.library.backup.history

import moe.boundless.data.library.backup.library.StopCheck

/**
 * Counts the records a merge has done and, every [HistoryBackup.CHECKPOINT] of them, asks whether to stop and reports progress.
 * A transaction is blocking, so a stop is a thrown `CancellationException` that rolls it back.
 */
internal class BackupTicker(
    private val stop: StopCheck,
    private val onProgress: (done: Int) -> Unit,
) {
    private var done = 0
    private var reported = 0

    /** The first check, before anything is read. */
    fun start() = stop.ensureActive()

    /** One more record is done. */
    fun step() {
        done++
        if (done % HistoryBackup.CHECKPOINT == 0) checkpoint()
    }

    /** The last check and report, once everything is read. */
    fun finish() = checkpoint()

    private fun checkpoint() {
        stop.ensureActive()
        if (done != reported) {
            reported = done
            onProgress(done)
        }
    }
}
