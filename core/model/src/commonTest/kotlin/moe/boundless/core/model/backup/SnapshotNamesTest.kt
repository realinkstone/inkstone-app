package moe.boundless.core.model.backup

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports of `auto_backup_prune_test.dart`, plus the UTC name and a property check on pruning. */
class SnapshotNamesTest {
    private fun name(day: Int) = "boundless-auto-backup-2026-09-${day.toString().padStart(2, '0')}T10-00-00-000.boundlessbk"

    @Test
    fun `keep 0 Unlimited prunes nothing`() {
        val names = (1..8).map(::name)

        assertTrue(SnapshotNames.filesToPrune(names, 0).isEmpty())
        assertTrue(SnapshotNames.filesToPrune(names, -1).isEmpty())
    }

    @Test
    fun `keep 5 with 8 files drops the 3 oldest`() {
        val names = (8 downTo 1).map(::name)

        assertEquals(listOf(name(1), name(2), name(3)), SnapshotNames.filesToPrune(names, 5))
    }

    @Test
    fun `nothing is pruned at or under the keep count`() {
        val names = (1..5).map(::name)

        assertTrue(SnapshotNames.filesToPrune(names, 5).isEmpty())
        assertTrue(SnapshotNames.filesToPrune(names, 30).isEmpty())
    }

    @Test
    fun `foreign files are neither counted nor selected`() {
        val names =
            (1..4).map(::name) +
                listOf("boundless-backup-2026-01-01.boundlessbk", "notes.txt", "Boundless2-export.json")

        assertEquals(listOf(name(1)), SnapshotNames.filesToPrune(names, 3))
        assertTrue(SnapshotNames.filesToPrune(names, 4).isEmpty())
    }

    @Test
    fun `legacy plain json snapshots with the own prefix still count`() {
        val legacy = "boundless-auto-backup-2026-01-01T00-00-00-000.json"

        assertEquals(listOf(legacy), SnapshotNames.filesToPrune(listOf(legacy, name(1), name(2)), 2))
    }

    @Test
    fun `isAutoBackupFileName matches the own pattern only`() {
        assertTrue(SnapshotNames.isAutoBackupFileName(name(1)))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-backup-2026-09-01.boundlessbk"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-x.txt"))
    }

    @Test
    fun `the pattern needs something between the prefix and the extension`() {
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-.boundlessbk"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-.json"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-boundlessbk"))
        assertTrue(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-x.boundlessbk"))
        assertTrue(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-a.json.json"))
    }

    @Test
    fun `a line break in the name is not part of the pattern`() {
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-a\n.boundlessbk"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-a.boundlessbk\n"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-a\r.json"))
    }

    @Test
    fun `the case and the directory part are not forgiven`() {
        assertFalse(SnapshotNames.isAutoBackupFileName("Boundless-auto-backup-x.boundlessbk"))
        assertFalse(SnapshotNames.isAutoBackupFileName("boundless-auto-backup-x.BOUNDLESSBK"))
        assertFalse(SnapshotNames.isAutoBackupFileName("old/boundless-auto-backup-x.boundlessbk"))
    }

    @Test
    fun `the auto name is the UTC time with milliseconds`() {
        assertEquals("boundless-auto-backup-2026-02-10T18-45-30-250.boundlessbk", SnapshotNames.autoName(1_770_749_130_250L))
        assertEquals("boundless-auto-backup-1970-01-01T00-00-00-000.boundlessbk", SnapshotNames.autoName(0L))
        assertEquals("boundless-auto-backup-2026-12-31T23-59-59-999.boundlessbk", SnapshotNames.autoName(1_798_761_599_999L))
    }

    @Test
    fun `an auto name is an own file name`() {
        assertTrue(SnapshotNames.isAutoBackupFileName(SnapshotNames.autoName(1_788_256_800_000L)))
    }

    @Test
    fun `names sort in the order of time`() {
        val random = Random(7)
        val times = List(300) { random.nextLong(0L, 4_102_444_800_000L) }.distinct()

        val byName = times.associateBy { SnapshotNames.autoName(it) }

        assertEquals(times.sorted(), byName.keys.sorted().map { byName.getValue(it) })
    }

    @Test
    fun `pruning never picks a foreign file`() {
        val random = Random(11)
        val foreign =
            listOf("notes.txt", "boundless-backup-2026-01-01.boundlessbk", "Boundless2-export.json", "boundless-auto-backup-.json", "")
        repeat(200) {
            val own = List(random.nextInt(0, 12)) { SnapshotNames.autoName(random.nextLong(0L, 4_102_444_800_000L)) }.distinct()
            val names = (own + foreign.shuffled(random).take(random.nextInt(0, foreign.size + 1))).shuffled(random)
            val keep = random.nextInt(-1, 8)

            val pruned = SnapshotNames.filesToPrune(names, keep)

            assertTrue(pruned.all { it in own }, "foreign file picked from $names")
            assertEquals(if (keep <= 0) 0 else maxOf(0, own.size - keep), pruned.size)
            val survivors = own - pruned.toSet()
            assertTrue(pruned.all { gone -> survivors.all { gone < it } }, "a newer file was pruned")
        }
    }
}
