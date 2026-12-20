package app.inkstone.ios.platform

import app.inkstone.ios.IosGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.NotificationTexts
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.settings.notifications.NotificationPermissionState
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import moe.boundless.feature.settings.notifications.ReminderPlans
import moe.boundless.feature.settings.notifications.ScheduledReminder
import moe.boundless.feature.shell.AppLinkRequests
import org.koin.mp.KoinPlatform
import platform.Foundation.NSDateComponents
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatus
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import kotlin.coroutines.resume

/** The system's notification centre: the permission, the new chapter banners and the planned reminders. */
internal object IosNotifications {
    /** The link a tap opens, as on Android: the Library. */
    const val LIBRARY_LINK = "boundless://library"

    private const val LINK_KEY = "link"
    private const val UPDATES_THREAD = "library_updates"
    private const val REMINDERS_THREAD = "reminders"
    private const val GROUPED_ID = "library_updates.summary"
    private const val TITLE_PREFIX = "library_updates.title."
    private const val REMINDER_PREFIX = "reminder."

    private val center: UNUserNotificationCenter get() = UNUserNotificationCenter.currentNotificationCenter()

    // The centre holds its delegate weakly, so it is kept here for the life of the process.
    private val delegate = IosNotificationDelegate()
    private var delegateSet = false

    /** Shows banners while the app is in front and opens the Library on a tap. Set before launch ends, and again at start to be sure. */
    fun installDelegate() {
        if (delegateSet) return
        delegateSet = true
        center.delegate = delegate
    }

    suspend fun status(): UNAuthorizationStatus =
        suspendCancellableCoroutine { done ->
            center.getNotificationSettingsWithCompletionHandler { settings ->
                if (done.isActive) done.resume(settings?.authorizationStatus ?: UNAuthorizationStatusNotDetermined)
            }
        }

    fun allows(status: UNAuthorizationStatus): Boolean =
        status == UNAuthorizationStatusAuthorized || status == UNAuthorizationStatusProvisional || status == UNAuthorizationStatusEphemeral

    /** Asks for the permission when it is still undecided. Returns whether notifications are allowed after. */
    suspend fun request(beforeAsking: () -> Unit = {}): Boolean {
        val now = status()
        if (allows(now)) return true
        if (now != UNAuthorizationStatusNotDetermined) return false
        withContext(Dispatchers.Main) { beforeAsking() }
        return suspendCancellableCoroutine { done ->
            center.requestAuthorizationWithOptions(
                UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
            ) { granted, _ -> if (done.isActive) done.resume(granted) }
        }
    }

    /** Posts what a background check found. A later check posting the same title replaces its banner. */
    suspend fun post(content: NewChaptersNotification) {
        if (!allows(status())) return
        when (content) {
            is NewChaptersNotification.PerTitle -> {
                content.items.forEachIndexed { index, item ->
                    // A title kept out of sight is never named on the lock screen: its banner says only that chapters came.
                    val title = if (item.secret) NotificationTexts.current.genericTitle() else item.title
                    val body = if (item.secret) NotificationTexts.current.genericBody() else item.body
                    val id = TITLE_PREFIX + item.key.ifEmpty { index.toString() }
                    add(id, title, body, UPDATES_THREAD, LIBRARY_LINK, trigger = null)
                }
            }

            is NewChaptersNotification.Grouped -> {
                val body = if (content.lines.isEmpty()) content.summary else content.lines.joinToString("\n")
                add(GROUPED_ID, content.title, body, UPDATES_THREAD, LIBRARY_LINK, trigger = null)
            }
        }
    }

    /** Replaces the planned reminders with [plan]: what no longer holds is taken back, and each day keeps its own id. */
    suspend fun schedule(plan: List<ScheduledReminder>) {
        val pending = pendingIds().filter { it.startsWith(REMINDER_PREFIX) }
        val wanted = plan.map { it.id }.toSet()
        val stale = pending.filter { it !in wanted }
        if (stale.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(stale)
        if (plan.isEmpty() || !allows(status())) return
        for (reminder in plan) {
            val date =
                NSDateComponents().apply {
                    year = reminder.year.toLong()
                    month = reminder.month.toLong()
                    day = reminder.day.toLong()
                    hour = reminder.hour.toLong()
                    minute = 0
                }
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(date, repeats = false)
            add(reminder.id, reminder.title, reminder.body, REMINDERS_THREAD, LIBRARY_LINK, trigger)
        }
    }

    /** Opens the link a tapped notification carries, starting the app's graph if a tap launched it. */
    fun open(notification: UNNotification) {
        val link = notification.request.content.userInfo[LINK_KEY] as? String ?: return
        IosGraph.start()
        KoinPlatform.getKoin().get<AppLinkRequests>().offer(link)
    }

    private suspend fun pendingIds(): List<String> =
        suspendCancellableCoroutine { done ->
            center.getPendingNotificationRequestsWithCompletionHandler { requests ->
                val ids = requests.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier }
                if (done.isActive) done.resume(ids)
            }
        }

    private fun add(
        id: String,
        title: String,
        body: String,
        thread: String,
        link: String,
        trigger: UNNotificationTrigger?,
    ) {
        val content =
            UNMutableNotificationContent().apply {
                setTitle(title)
                setBody(body)
                setThreadIdentifier(thread)
                setSound(UNNotificationSound.defaultSound)
                setUserInfo(mapOf<Any?, Any?>(LINK_KEY to link))
            }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, trigger), withCompletionHandler = null)
    }
}

/** Banners show while the app is in front, as Android shows them; a tap opens the link the notification carries. */
internal class IosNotificationDelegate :
    NSObject(),
    UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) {
        withCompletionHandler(
            UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
        )
    }

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        runCatching { IosNotifications.open(didReceiveNotificationResponse.notification) }
        withCompletionHandler()
    }
}

/** The iPhone half of the Notifications page: the system permission, its settings, and the planned reminders. */
internal class IosNotificationsPlatform(
    private val plans: ReminderPlans,
    private val gate: () -> AppLockGate?,
) : NotificationsPlatform {
    override suspend fun permission(): NotificationPermissionState {
        val status = IosNotifications.status()
        return when {
            IosNotifications.allows(status) -> NotificationPermissionState.Allowed
            status == UNAuthorizationStatusDenied -> NotificationPermissionState.Denied
            else -> NotificationPermissionState.Unknown
        }
    }

    // The system's question is a sheet the app asked for, so it is no absence for Lock After "Always".
    override suspend fun requestPermission(): Boolean = IosNotifications.request { gate()?.expectAbsence() }

    override fun openSystemSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenNotificationSettingsURLString) ?: return
        gate()?.expectAbsence()
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    override val hasBackgroundGuide: Boolean = false

    override fun openBackgroundGuide() = Unit

    override suspend fun refreshReminders() {
        IosNotifications.schedule(plans.current())
    }
}
