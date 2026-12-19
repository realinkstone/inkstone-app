package moe.boundless.data.library.backup.library

import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb

/** The real port over the production schema in memory, on real dispatchers because a merge is a blocking transaction. */
internal class SqlHarness : BackupHarness {
    val db = LibraryDb()
    val clock = FixedClock()
    val log = InMemoryErrorLog()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    override val backup: LibraryBackup = SqlLibraryBackup(db.database, dispatchers, log, clock)

    override fun setNow(millis: Long) = clock.advanceTo(millis)

    override fun close() = db.close()
}

/** The contract against the SQL port. */
class SqlLibraryBackupContractTest : LibraryBackupContract() {
    override fun newHarness(): BackupHarness = SqlHarness()
}
