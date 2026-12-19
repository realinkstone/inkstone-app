package moe.boundless.kmp.permissions

import android.hardware.biometrics.BiometricManager
import moe.boundless.feature.settings.permissions.PermissionAction
import moe.boundless.feature.settings.permissions.PermissionId
import moe.boundless.feature.settings.permissions.PermissionRules
import moe.boundless.feature.settings.permissions.PermissionStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What the system's answers mean to the Permissions page. */
class PermissionReadingsTest {
    @Test
    fun `notifications are on when a notification can be shown`() {
        val report = PermissionReadings.notifications(permissionGranted = true, canPost = true, askedBefore = false)

        assertEquals(PermissionStatus.Granted, report.status)
        assertEquals(PermissionAction.NoAction, PermissionRules.action(report))
    }

    @Test
    fun `a reader never asked is offered the system's question`() {
        val report = PermissionReadings.notifications(permissionGranted = false, canPost = false, askedBefore = false)

        assertEquals(PermissionStatus.NotAsked, report.status)
        assertEquals(PermissionAction.Allow, PermissionRules.action(report))
    }

    @Test
    fun `a refusal goes to the settings because the question is shown once`() {
        val report = PermissionReadings.notifications(permissionGranted = false, canPost = false, askedBefore = true)

        assertEquals(PermissionStatus.Denied, report.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(report))
    }

    @Test
    fun `notifications switched off in the settings go back to the settings`() {
        // Granted the permission, then turned the app's notifications off there. Before Android 13 this is the only way to be off.
        val report = PermissionReadings.notifications(permissionGranted = true, canPost = false, askedBefore = false)

        assertEquals(PermissionStatus.Denied, report.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(report))
    }

    @Test
    fun `live updates need notifications first and then their own switch`() {
        val off = PermissionReadings.liveUpdates(notificationsAllowed = false, canPostPromoted = true)
        val on = PermissionReadings.liveUpdates(notificationsAllowed = true, canPostPromoted = true)
        val refused = PermissionReadings.liveUpdates(notificationsAllowed = true, canPostPromoted = false)

        assertEquals(PermissionStatus.NotReady, off.status)
        assertEquals(PermissionAction.NoAction, PermissionRules.action(off))
        assertEquals(PermissionStatus.Granted, on.status)
        assertEquals(PermissionStatus.Denied, refused.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(refused))
    }

    @Test
    fun `an optimized app is limited, not refused, and the list of apps is one tap away`() {
        val optimized = PermissionReadings.background(ignoringBatteryOptimizations = false)
        val free = PermissionReadings.background(ignoringBatteryOptimizations = true)

        assertEquals(PermissionStatus.Limited, optimized.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(optimized))
        assertEquals(PermissionStatus.Granted, free.status)
        assertEquals(PermissionAction.NoAction, PermissionRules.action(free))
    }

    @Test
    fun `only the build that updates itself has a row for installing updates`() {
        assertNull(PermissionReadings.installUpdates(selfUpdate = false, canInstall = false))
        assertNull(PermissionReadings.installUpdates(selfUpdate = false, canInstall = true))
        val allowed = assertNotNull(PermissionReadings.installUpdates(selfUpdate = true, canInstall = true))
        val refused = assertNotNull(PermissionReadings.installUpdates(selfUpdate = true, canInstall = false))

        assertEquals(PermissionStatus.Granted, allowed.status)
        assertEquals(PermissionStatus.Denied, refused.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(refused))
        assertEquals(PermissionAction.NoAction, PermissionRules.action(allowed))
    }

    @Test
    fun `a sensor that is ready, empty or busy has a row and a missing one has none`() {
        val ready = assertNotNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_SUCCESS))
        val empty = assertNotNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED))
        val busy = assertNotNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE))
        val outdated = assertNotNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED))

        assertEquals(PermissionStatus.Granted, ready.status)
        assertEquals(PermissionStatus.NotReady, empty.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(empty))
        assertEquals(PermissionStatus.NotReady, busy.status)
        assertEquals(PermissionAction.NoAction, PermissionRules.action(busy))
        assertEquals(PermissionStatus.NotReady, outdated.status)
        assertNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE))
        // The answers of the support library, which a phone's own manager never gives.
        assertNull(PermissionReadings.biometric(-1))
        assertNull(PermissionReadings.biometric(-2))
    }

    @Test
    fun `biometrics switched off for apps are refused and the settings are one tap away`() {
        val report = assertNotNull(PermissionReadings.biometric(BiometricManager.BIOMETRIC_ERROR_NOT_ENABLED_FOR_APPS))

        assertEquals(PermissionStatus.Denied, report.status)
        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(report))
    }

    @Test
    fun `the downloads folder has a row only when the reader chose one`() {
        assertNull(PermissionReadings.downloadFolder(chosen = false, inUse = false, writable = false))
    }

    @Test
    fun `a chosen folder is ready only while downloads use it and it can be written`() {
        val ready = assertNotNull(PermissionReadings.downloadFolder(chosen = true, inUse = true, writable = true))
        val fellBack = assertNotNull(PermissionReadings.downloadFolder(chosen = true, inUse = false, writable = true))
        val cardOut = assertNotNull(PermissionReadings.downloadFolder(chosen = true, inUse = true, writable = false))

        assertEquals(PermissionId.DownloadFolder, ready.id)
        assertEquals(PermissionStatus.Granted, ready.status)
        assertEquals(PermissionStatus.NotReady, fellBack.status)
        assertEquals(PermissionStatus.NotReady, cardOut.status)
        assertEquals(PermissionAction.ChooseFolder, PermissionRules.action(cardOut))
        assertEquals(PermissionAction.NoAction, PermissionRules.action(ready))
    }
}
