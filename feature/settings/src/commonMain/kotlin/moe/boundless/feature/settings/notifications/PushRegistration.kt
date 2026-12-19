package moe.boundless.feature.settings.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import moe.boundless.core.preferences.PushPreferences
import moe.boundless.data.account.push.DeviceTokens

/** What turning push on came to. */
public sealed interface PushEnable {
    public data object Enabled : PushEnable

    public data object Denied : PushEnable

    public data object Unavailable : PushEnable

    public data class Failed(
        val message: String,
    ) : PushEnable
}

/**
 * Push notifications on this device: the reader's choice, the platform's push service, and the token kept for the signed in
 * account so the site can send to it (the Flutter `PushNotificationService`). A token is saved when push is turned on, again
 * when the service renews it, and when the reader signs in later; it is removed when push is turned off.
 */
public class PushRegistration(
    private val preferences: PushPreferences,
    private val tokens: DeviceTokens,
    private val client: PushClient,
    private val signedIn: Flow<Boolean>,
) {
    public val enabled: Flow<Boolean> get() = preferences.enabled

    public suspend fun isAvailable(): Boolean = client.isAvailable()

    /** Turns push on: the permission, this device's token, and the choice kept. A token that cannot be saved now is saved on the next start. */
    public suspend fun enable(): PushEnable {
        if (!client.isAvailable()) return PushEnable.Unavailable
        return when (val start = client.start()) {
            PushStart.Denied -> {
                PushEnable.Denied
            }

            is PushStart.Failed -> {
                PushEnable.Failed(start.message)
            }

            is PushStart.Token -> {
                preferences.setEnabled(true)
                tokens.register(start.token, client.platform)
                PushEnable.Enabled
            }
        }
    }

    /** Turns push off and, as well as it can, takes this device's token off the server. */
    public suspend fun disable() {
        preferences.setEnabled(false)
        val token = client.token()
        if (token != null) tokens.remove(token)
        client.stop()
    }

    /** At the start of the app, and after signing in: saves this device's token again when push is on. */
    public suspend fun resume() {
        if (!preferences.isEnabled() || !client.isAvailable()) return
        val start = client.start()
        if (start is PushStart.Token) tokens.register(start.token, client.platform)
    }

    /** The push service renewed this device's token. */
    public suspend fun onNewToken(token: String) {
        if (preferences.isEnabled()) tokens.register(token, client.platform)
    }

    /** Runs [resume] each time a reader signs in, for as long as it is collected: a token is only kept for a signed in account. */
    public suspend fun resumeOnSignIn() {
        signedIn.distinctUntilChanged().filter { it }.collect { resume() }
    }
}
