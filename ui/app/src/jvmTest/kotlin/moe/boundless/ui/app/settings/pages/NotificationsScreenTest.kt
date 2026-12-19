package moe.boundless.ui.app.settings.pages

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.feature.settings.notifications.NotificationPermissionState
import moe.boundless.feature.settings.notifications.NotificationsEvent
import moe.boundless.feature.settings.notifications.NotificationsUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.mint.LocalMintDesktop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NotificationsScreenTest {
    private val loaded =
        NotificationsUiState(
            isLoaded = true,
            pushAvailable = true,
            permission = NotificationPermissionState.Allowed,
            chaptersPerWeek = 5,
            completedThisWeek = 2,
        )

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { NotificationsScreen(NotificationsUiState(), {}, {}, animate = false) }
            onNodeWithTag("notifications_list").assertIsDisplayed()
            onNodeWithTag("notifications_streak").assertDoesNotExist()
            onNodeWithTag("notifications_push").assertDoesNotExist()
        }

    @Test
    fun `each switch sends its event`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded, sent.send, {}, animate = false) }
            tap("notifications_push")
            tap("notifications_streak")
            tap("notifications_weekly")
            assertEquals(
                listOf(NotificationsEvent.SetPush(true), NotificationsEvent.SetStreak(true), NotificationsEvent.SetWeeklyGoal(true)),
                sent.all,
            )
        }

    @Test
    fun `an enabled switch sends off`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded.copy(streakEnabled = true), sent.send, {}, animate = false) }
            tap("notifications_streak")
            assertEquals(listOf<NotificationsEvent>(NotificationsEvent.SetStreak(false)), sent.all)
        }

    @Test
    fun `push without a channel sends nothing and says so`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded.copy(pushAvailable = false), sent.send, {}, animate = false) }
            onNodeWithText("Not set up yet", ignoreCase = true).assertIsDisplayed()
            tap("notifications_push")
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `a busy page ignores every switch`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded.copy(busy = true), sent.send, {}, animate = false) }
            tap("notifications_push")
            tap("notifications_streak")
            tap("notifications_weekly")
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `no push channel hides the status and the push switch`() =
        runComposeUiTest {
            mint { NotificationsScreen(loaded, {}, {}, animate = false, showPush = false) }
            onNodeWithTag("notifications_status").assertDoesNotExist()
            onNodeWithTag("notifications_push").assertDoesNotExist()
            onNodeWithTag("notifications_streak").assertExists()
        }

    @Test
    fun `the desktop page has no push or goal rows`() =
        runComposeUiTest {
            mint { CompositionLocalProvider(LocalMintDesktop provides true) { NotificationsScreen(loaded, {}, {}, animate = false) } }
            for (tag in listOf("status", "push", "streak", "target_more")) onNodeWithTag("notifications_$tag").assertDoesNotExist()
        }

    @Test
    fun `the target stepper moves by one and stops at its ends`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded, sent.send, {}, animate = false) }
            tap("notifications_target_more")
            tap("notifications_target_less")
            assertEquals(
                listOf<NotificationsEvent>(NotificationsEvent.SetChaptersPerWeek(6), NotificationsEvent.SetChaptersPerWeek(4)),
                sent.all,
            )
        }

    @Test
    fun `the stepper is off at its limits`() =
        runComposeUiTest {
            mint { NotificationsScreen(loaded.copy(chaptersPerWeek = 1), {}, {}, animate = false) }
            onNodeWithTag("notifications_target_less").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `the progress of the week shows`() =
        runComposeUiTest {
            mint { NotificationsScreen(loaded, {}, {}, animate = false) }
            onNodeWithText("2 chapters read this week", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the device row words the permission and opens system settings`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded.copy(permission = NotificationPermissionState.Denied), sent.send, {}, animate = false) }
            onNodeWithText("Turned off in system settings", ignoreCase = true).assertIsDisplayed()
            tap("notifications_device_settings")
            assertEquals(listOf<NotificationsEvent>(NotificationsEvent.OpenSystemSettings), sent.all)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<NotificationsEvent>()
            mint { NotificationsScreen(loaded.copy(message = UserMessage(9, "Reminder set")), sent.send, {}, animate = false) }
            onNodeWithText("Reminder set", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Reminder set", ignoreCase = true).performClick()
            assertTrue(NotificationsEvent.MessageShown(9) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { NotificationsScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
