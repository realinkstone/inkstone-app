package moe.boundless.data.library.backup.library

/** The property tests against the SQL port. */
class SqlLibraryBackupPropertyTest : LibraryBackupPropertyContract() {
    override fun newHarness(): BackupHarness = SqlHarness()
}

/** The property tests against the fake. */
class FakeLibraryBackupPropertyTest : LibraryBackupPropertyContract() {
    override fun newHarness(): BackupHarness = fakeHarness()
}
