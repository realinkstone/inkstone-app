package moe.boundless.kmp.permissions

import android.hardware.biometrics.BiometricManager
import moe.boundless.feature.settings.permissions.PermissionId
import moe.boundless.feature.settings.permissions.PermissionReport
import moe.boundless.feature.settings.permissions.PermissionStatus

/** What the system's answers mean to the Permissions page, as plain functions of those answers so a JVM test pins every case. */
internal object PermissionReadings {
    /**
     * Notifications. [permissionGranted] is the runtime permission, which only Android 13 and later have; before that it is true and the
     * system's switch for the app decides. [canPost] is whether a notification can be shown now, both together. The system shows its
     * question once, so a refusal that was [askedBefore] goes to the settings, as does a reader who granted the permission and then
     * switched notifications off there.
     */
    fun notifications(
        permissionGranted: Boolean,
        canPost: Boolean,
        askedBefore: Boolean,
    ): PermissionReport {
        val id = PermissionId.Notifications
        return when {
            canPost -> PermissionReport(id, PermissionStatus.Granted)
            !permissionGranted && !askedBefore -> PermissionReport(id, PermissionStatus.NotAsked, canPrompt = true, canOpenSettings = true)
            else -> PermissionReport(id, PermissionStatus.Denied, canOpenSettings = true)
        }
    }

    /** Live updates (Android 16): nothing shows while notifications are off, so that comes first; then the app's own switch for them. */
    fun liveUpdates(
        notificationsAllowed: Boolean,
        canPostPromoted: Boolean,
    ): PermissionReport {
        val id = PermissionId.LiveUpdates
        return when {
            !notificationsAllowed -> PermissionReport(id, PermissionStatus.NotReady)
            canPostPromoted -> PermissionReport(id, PermissionStatus.Granted)
            else -> PermissionReport(id, PermissionStatus.Denied, canOpenSettings = true)
        }
    }

    /** Background running: the app works in the background either way, so being optimized is limited and not refused. */
    fun background(ignoringBatteryOptimizations: Boolean): PermissionReport {
        val id = PermissionId.Background
        return if (ignoringBatteryOptimizations) {
            PermissionReport(id, PermissionStatus.Granted)
        } else {
            PermissionReport(id, PermissionStatus.Limited, canOpenSettings = true)
        }
    }

    /**
     * Installing an update from inside the app. Only the GitHub APK build ([selfUpdate]) does that, so the Play build has no row. The
     * reader allows it once for the app, on the system's "install unknown apps" page.
     */
    fun installUpdates(
        selfUpdate: Boolean,
        canInstall: Boolean,
    ): PermissionReport? {
        val id = PermissionId.InstallUpdates
        return when {
            !selfUpdate -> null
            canInstall -> PermissionReport(id, PermissionStatus.Granted)
            else -> PermissionReport(id, PermissionStatus.Denied, canOpenSettings = true)
        }
    }

    /**
     * The fingerprint or face that App Lock can use, from what `BiometricManager.canAuthenticate` answered. A device with no sensor, or
     * one the system cannot tell about, has no row. Nothing enrolled, or biometrics switched off for apps, can be fixed in the settings;
     * a sensor that is busy or waiting for a security update cannot.
     */
    fun biometric(answer: Int): PermissionReport? {
        val id = PermissionId.Biometrics
        return when (answer) {
            BiometricManager.BIOMETRIC_SUCCESS -> PermissionReport(id, PermissionStatus.Granted)
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> PermissionReport(id, PermissionStatus.NotReady, canOpenSettings = true)
            BiometricManager.BIOMETRIC_ERROR_NOT_ENABLED_FOR_APPS -> PermissionReport(id, PermissionStatus.Denied, canOpenSettings = true)
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> PermissionReport(id, PermissionStatus.NotReady)
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> PermissionReport(id, PermissionStatus.NotReady)
            else -> null
        }
    }

    /**
     * The folder the reader chose for saved chapters. No row while the app's own folder is in use. The chosen one is ready only when
     * downloads are going to it ([inUse]) and it can be written now: a card taken out makes at least one of them false.
     */
    fun downloadFolder(
        chosen: Boolean,
        inUse: Boolean,
        writable: Boolean,
    ): PermissionReport? {
        val id = PermissionId.DownloadFolder
        return when {
            !chosen -> null
            inUse && writable -> PermissionReport(id, PermissionStatus.Granted)
            else -> PermissionReport(id, PermissionStatus.NotReady)
        }
    }
}
