package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ScreenshotPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `app_lock_store_v1` against a blob the Flutter app writes. */
class AppLockBlobTest {
    private val key = "app_lock_store_v1"
    private val dart =
        parse(
            """{"isEnabled":true,"useFaceOrTouchId":false,"graceMinutes":15,"hideInAppSwitcher":true,
            |"screenshotPolicy":"blockBySafety","failedAttempts":4,"lockedUntilMillis":1790000000000}
            """.trimMargin(),
        )

    @Test
    fun `the adapter is filed under app lock`() {
        assertEquals(BackupSectionId.AppLock, BlobHarness().blob(key).section)
    }

    @Test
    fun `a fresh store reads the defaults and no lockout`() =
        runTest {
            val read = BlobHarness().blob(key).read()
            assertEquals(
                parse(
                    """{"isEnabled":false,"useFaceOrTouchId":true,"graceMinutes":5,"hideInAppSwitcher":false,"screenshotPolicy":"allow"}""",
                ),
                read,
            )
        }

    @Test
    fun `a device with a PIN keeps the lock on and the settings apply`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { it == key })
            assertIs<Outcome.Success<Unit>>(harness.blob(key).write(dart))
            assertEquals(
                AppLockSettings(true, false, 15, true, ScreenshotPolicy.BlockBySafety),
                harness.appLock.settings.first(),
            )
        }

    @Test
    fun `a device with no PIN cannot be locked by a file`() =
        runTest {
            val harness = BlobHarness()
            assertIs<Outcome.Success<Unit>>(harness.blob(key).write(dart))
            val settings = harness.appLock.settings.first()
            assertFalse(settings.isEnabled)
            assertEquals(15, settings.graceMinutes)
            assertTrue(settings.hideInAppSwitcher)
        }

    @Test
    fun `a file that asks for a new PIN keeps the lock on`() =
        runTest {
            val harness = BlobHarness()
            harness.blob(key).write(parse("""{"isEnabled":true,"needsNewPin":true}"""))
            val settings = harness.appLock.settings.first()
            assertTrue(settings.isEnabled)
            assertTrue(settings.needsNewPin)
        }

    @Test
    fun `a file never sets a lockout and export never writes one`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.blob(key).write(dart)
            assertEquals(LockoutState(), harness.appLock.lockout())
            val read = harness.blob(key).read()!!
            assertFalse(read.containsKey("failedAttempts"))
            assertFalse(read.containsKey("lockedUntilMillis"))
        }

    @Test
    fun `an unknown grace value reads as the default and unknown fields ride along`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.blob(key).write(parse("""{"isEnabled":true,"graceMinutes":7,"futureField":"x"}"""))
            assertEquals(
                5,
                harness.appLock.settings
                    .first()
                    .graceMinutes,
            )
            assertEquals("x", harness.blob(key).read()!!.str("futureField"))
        }

    @Test
    fun `a restore never turns an active lock off`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.appLock.update { AppLockSettings(isEnabled = true, graceMinutes = 5) }
            harness.blob(key).write(parse("""{"isEnabled":false,"graceMinutes":15}"""))
            assertTrue(
                harness.appLock.settings
                    .first()
                    .isEnabled,
            )
        }

    @Test
    fun `a restore never lengthens Lock After or relaxes the cover and screenshots`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.appLock.update {
                AppLockSettings(
                    isEnabled = true,
                    useBiometric = false,
                    graceMinutes = 1,
                    hideInAppSwitcher = true,
                    screenshotPolicy = ScreenshotPolicy.BlockAlways,
                )
            }
            harness.blob(key).write(
                parse(
                    """{"isEnabled":true,"useFaceOrTouchId":true,"graceMinutes":0,"hideInAppSwitcher":false,"screenshotPolicy":"allow"}""",
                ),
            )
            assertEquals(
                AppLockSettings(true, false, 1, true, ScreenshotPolicy.BlockAlways),
                harness.appLock.settings.first(),
            )
        }

    @Test
    fun `a restore may shorten Lock After and tighten screenshots of an active lock`() =
        runTest {
            val harness = BlobHarness(pin = DevicePin { true })
            harness.appLock.update { AppLockSettings(isEnabled = true, graceMinutes = 0) }
            harness.blob(key).write(parse("""{"isEnabled":true,"graceMinutes":-1,"screenshotPolicy":"blockAlways"}"""))
            val settings = harness.appLock.settings.first()
            assertEquals(AppLockSettings.GRACE_ALWAYS, settings.graceMinutes)
            assertEquals(ScreenshotPolicy.BlockAlways, settings.screenshotPolicy)
        }
}
