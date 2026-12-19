package moe.boundless.kmp.permissions

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.data.downloads.DownloadsLocation
import moe.boundless.feature.settings.permissions.PermissionId
import moe.boundless.feature.settings.permissions.PermissionReport
import moe.boundless.feature.settings.permissions.PermissionStatus
import moe.boundless.feature.settings.permissions.PermissionsPlatform
import moe.boundless.kmp.BuildConfig
import moe.boundless.kmp.library.updatespage.NotificationAsk
import moe.boundless.kmp.library.updatespage.PreferencesNotificationAsk
import moe.boundless.kmp.updates.NotificationPermission
import moe.boundless.kmp.updates.NotificationPoster
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.File

/** The Android half of the Permissions page: what the system says about each permission, its one question, and its settings. */
internal val androidPermissionsModule =
    module {
        single { AndroidPermissionsPlatform(androidContext(), get()) } bind PermissionsPlatform::class
    }

internal class AndroidPermissionsPlatform(
    context: Context,
    private val downloads: DownloadsLocation,
) : PermissionsPlatform {
    private val appContext = context.applicationContext
    private val poster = NotificationPoster(appContext)
    private val asked: NotificationAsk = PreferencesNotificationAsk(appContext)
    private var pending: CompletableDeferred<Boolean>? = null

    /** Set by the page while it is on screen: shows the system's permission request. */
    @Volatile
    var requestLauncher: ((String) -> Unit)? = null

    /** The page hands the result of the system's request back. */
    fun onPermissionResult() {
        pending?.complete(poster.canPost())
        pending = null
    }

    override suspend fun check(): List<PermissionReport> =
        withContext(Dispatchers.IO) {
            val notifications = reading { notifications() }
            val notificationsOn = notifications?.status == PermissionStatus.Granted
            listOfNotNull(
                notifications,
                reading { liveUpdates(notificationsOn) },
                reading { background() },
                reading { installUpdates() },
                reading { biometric() },
                reading { downloadFolder() },
            )
        }

    override suspend fun request(id: PermissionId): Boolean {
        // Only notifications have a question to show, and Android 13 is the first version that has it.
        if (id != PermissionId.Notifications) return false
        if (poster.canPost()) return true
        if (Build.VERSION.SDK_INT < NotificationPermission.FIRST_SDK_WITH_PERMISSION) return false
        val launcher = requestLauncher ?: return false
        // Noted before it is shown, so a process that dies behind the dialog never asks twice.
        withContext(Dispatchers.IO) { asked.markAsked() }
        val answer = CompletableDeferred<Boolean>()
        pending = answer
        withContext(Dispatchers.Main) { launcher(Manifest.permission.POST_NOTIFICATIONS) }
        return answer.await()
    }

    override fun openSettings(id: PermissionId) {
        val intent = settingsIntent(id) ?: return
        try {
            appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // A phone maker may have left a page out. The app's own page of the system settings is always there.
            appContext.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${appContext.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    // The ones left out (mobile data, the downloads folder, iCloud, photos, camera) have no page of the system's settings on Android.
    private fun settingsIntent(id: PermissionId): Intent? =
        when (id) {
            PermissionId.Notifications -> notificationSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            PermissionId.LiveUpdates -> liveUpdatesSettings()
            PermissionId.Background -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            PermissionId.InstallUpdates -> unknownAppsSettings()
            PermissionId.Biometrics -> biometricSettings()
            else -> null
        }

    private fun notificationSettings(action: String): Intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)

    private fun unknownAppsSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${appContext.packageName}".toUri())

    private fun liveUpdatesSettings(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            notificationSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
        } else {
            notificationSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }

    // Enrolling is the fix for an empty sensor. For one switched off for apps the security settings hold the switch.
    private fun biometricSettings(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && biometricAnswer() == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }

    // A reading the system refuses leaves its row out, and never the page.
    private inline fun reading(read: () -> PermissionReport?): PermissionReport? = runCatching(read).getOrNull()

    private fun notifications(): PermissionReport {
        val needsPermission = Build.VERSION.SDK_INT >= NotificationPermission.FIRST_SDK_WITH_PERMISSION
        val granted =
            !needsPermission ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return PermissionReadings.notifications(granted, canPost = poster.canPost(), askedBefore = asked.askedBefore())
    }

    private fun liveUpdates(notificationsAllowed: Boolean): PermissionReport? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return null
        return PermissionReadings.liveUpdates(notificationsAllowed, manager.canPostPromotedNotifications())
    }

    private fun background(): PermissionReport? {
        val power = appContext.getSystemService(PowerManager::class.java) ?: return null
        return PermissionReadings.background(power.isIgnoringBatteryOptimizations(appContext.packageName))
    }

    private fun installUpdates(): PermissionReport? {
        val canInstall = appContext.packageManager.canRequestPackageInstalls()
        return PermissionReadings.installUpdates(selfUpdate = BuildConfig.SELF_UPDATE, canInstall = canInstall)
    }

    // The platform manager answers by kind of sensor from Android 11. Before that nothing says whether one is enrolled, so there is no row.
    private fun biometric(): PermissionReport? = biometricAnswer()?.let(PermissionReadings::biometric)

    private fun biometricAnswer(): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = appContext.getSystemService(BiometricManager::class.java) ?: return null
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    }

    private fun downloadFolder(): PermissionReport? {
        val chosen = downloads.chosen()
        val folder = chosen?.let { File(it.toString()) }
        val writable = folder != null && folder.isDirectory && folder.canWrite()
        return PermissionReadings.downloadFolder(chosen = chosen != null, inUse = downloads.usingChosen(), writable = writable)
    }
}
