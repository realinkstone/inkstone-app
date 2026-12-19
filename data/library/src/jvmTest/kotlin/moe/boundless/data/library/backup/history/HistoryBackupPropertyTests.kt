package moe.boundless.data.library.backup.history

/** The property tests against the SQL port. */
class SqlHistoryBackupPropertyTest : HistoryBackupPropertyContract() {
    override fun newHarness(cap: Int): HistoryHarness = SqlHistoryHarness(cap)
}

/** The property tests against the fake. */
class FakeHistoryBackupPropertyTest : HistoryBackupPropertyContract() {
    override fun newHarness(cap: Int): HistoryHarness = FakeHistoryHarness(cap)
}
