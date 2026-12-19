package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ParentalSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `parental_controls_store_v1` against a blob the Flutter app writes. */
class ParentalControlsBlobTest {
    private val key = "parental_controls_store_v1"
    private val dart =
        parse(
            """{"isReadingHoursEnabled":true,"readingHoursStartMinute":420,"readingHoursEndMinute":1260,
            |"blockedGenreKeywords":["gore","Ecchi"],"failedAttempts":3,"lockedUntilMillis":1790000000000}
            """.trimMargin(),
        )

    @Test
    fun `the adapter is filed under parental controls`() {
        assertEquals(BackupSectionId.ParentalControls, BlobHarness().blob(key).section)
    }

    @Test
    fun `a fresh store reads the defaults`() =
        runTest {
            val read = BlobHarness().blob(key).read()
            assertEquals(
                parse(
                    """{"isReadingHoursEnabled":false,"readingHoursStartMinute":480,"readingHoursEndMinute":1320,"blockedGenreKeywords":[]}""",
                ),
                read,
            )
        }

    @Test
    fun `a device with a PIN keeps the reading hours on`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { it == key })
            assertIs<Outcome.Success<Unit>>(harness.blob(key).write(dart))
            assertEquals(ParentalSettings(true, 420, 1260, listOf("gore", "ecchi")), harness.parental.settings.first())
        }

    @Test
    fun `a device with no PIN cannot get reading hours from a file but keeps the keywords`() =
        runTest {
            val harness = BlobHarness()
            harness.blob(key).write(dart)
            val settings = harness.parental.settings.first()
            assertFalse(settings.readingHoursEnabled)
            assertEquals(listOf("gore", "ecchi"), settings.blockedKeywords)
            assertEquals(420, settings.startMinute)
        }

    @Test
    fun `a file that asks for a new PIN keeps the reading hours on`() =
        runTest {
            val harness = BlobHarness()
            harness.blob(key).write(parse("""{"isReadingHoursEnabled":true,"needsNewPin":true}"""))
            val settings = harness.parental.settings.first()
            assertTrue(settings.readingHoursEnabled)
            assertTrue(settings.needsNewPin)
        }

    @Test
    fun `a file never sets a lockout and export never writes one`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.blob(key).write(dart)
            assertEquals(LockoutState(), harness.parental.lockout())
            val read = harness.blob(key).read()!!
            assertFalse(read.containsKey("failedAttempts"))
            assertFalse(read.containsKey("lockedUntilMillis"))
        }

    @Test
    fun `unknown fields ride along`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.blob(key).write(parse("""{"isReadingHoursEnabled":false,"futureField":"x"}"""))
            assertEquals("x", harness.blob(key).read()!!.str("futureField"))
        }

    @Test
    fun `a restore never turns reading hours off or widens the window`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { it == key })
            harness.parental.update { ParentalSettings(true, 600, 900, listOf("gore")) }
            harness.blob(key).write(parse("""{"isReadingHoursEnabled":false,"readingHoursStartMinute":0,"readingHoursEndMinute":1439}"""))
            val settings = harness.parental.settings.first()
            assertTrue(settings.readingHoursEnabled)
            assertEquals(600, settings.startMinute)
            assertEquals(900, settings.endMinute)
        }

    @Test
    fun `a restore on a device with a PIN keeps the union of blocked keywords`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { it == key })
            harness.parental.update { ParentalSettings(false, 480, 1320, listOf("gore", "ntr")) }
            harness.blob(key).write(parse("""{"blockedGenreKeywords":["Ecchi","gore"]}"""))
            assertEquals(
                listOf("gore", "ntr", "ecchi"),
                harness.parental.settings
                    .first()
                    .blockedKeywords,
            )
        }

    @Test
    fun `a restore may turn reading hours on with the device PIN`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { it == key })
            harness.parental.update { ParentalSettings(false, 480, 1320, listOf("gore")) }
            harness.blob(key).write(parse("""{"isReadingHoursEnabled":true,"readingHoursStartMinute":420,"readingHoursEndMinute":1260}"""))
            val settings = harness.parental.settings.first()
            assertTrue(settings.readingHoursEnabled)
            assertEquals(420, settings.startMinute)
        }
}
