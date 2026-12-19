package moe.boundless.feature.settings.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.push.DevicePlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushRegistrationTest {
    private val prefs = FakePushPreferences()
    private val tokens = FakeDeviceTokens()
    private val client = FakePushClient()
    private val registration = PushRegistration(prefs, tokens, client, MutableStateFlow(true))

    @Test
    fun `a service that failed to start leaves push off`() =
        runTest {
            client.start = PushStart.Failed("no network")

            assertEquals(PushEnable.Failed("no network"), registration.enable())
            assertFalse(prefs.value.value)
            assertTrue(tokens.registered.isEmpty())
        }

    @Test
    fun `an unavailable service is not asked`() =
        runTest {
            client.available = false

            assertEquals(PushEnable.Unavailable, registration.enable())
            assertEquals(0, client.starts)
        }

    @Test
    fun `starting the app saves the token again only when push is on`() =
        runTest {
            registration.resume()
            assertTrue(tokens.registered.isEmpty())

            prefs.value.value = true
            registration.resume()
            assertEquals(listOf("tok-1" to DevicePlatform.Ios), tokens.registered)
        }

    @Test
    fun `a renewed token is saved only when push is on`() =
        runTest {
            registration.onNewToken("new-1")
            assertTrue(tokens.registered.isEmpty())

            prefs.value.value = true
            registration.onNewToken("new-2")
            assertEquals(listOf("new-2" to DevicePlatform.Ios), tokens.registered)
        }

    @Test
    fun `turning push off with no token only stops the service`() =
        runTest {
            client.current = null
            prefs.value.value = true

            registration.disable()

            assertFalse(prefs.value.value)
            assertTrue(tokens.removed.isEmpty())
            assertEquals(1, client.stops)
        }
}
