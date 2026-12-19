package moe.boundless.feature.settings.notifications

import moe.boundless.core.model.push.DevicePlatform

/** What starting push on this device came to. */
public sealed interface PushStart {
    /** The system allowed notifications and the push service gave this device's [token]. */
    public data class Token(
        val token: String,
    ) : PushStart

    /** The reader refused the system's permission prompt, or turned notifications off for the app. */
    public data object Denied : PushStart

    public data class Failed(
        val message: String,
    ) : PushStart
}

/**
 * The push service of the platform, which only the app can reach (Firebase Cloud Messaging on Android and Apple). A build without
 * the service configured is [NoPushClient], and the page says so.
 */
public interface PushClient {
    public val platform: DevicePlatform

    /** Whether this build has the push service configured and started. */
    public suspend fun isAvailable(): Boolean

    /** Asks for the system's permission, then for this device's token, and starts listening for messages. */
    public suspend fun start(): PushStart

    /** This device's token now, or null when it has none. */
    public suspend fun token(): String?

    /** Gives the token back to the service and stops listening, so nothing more is sent here. */
    public suspend fun stop()
}

/** A build with no push service: a graph with no push, and a test. */
public object NoPushClient : PushClient {
    override val platform: DevicePlatform = DevicePlatform.Android

    override suspend fun isAvailable(): Boolean = false

    override suspend fun start(): PushStart = PushStart.Failed(NOT_SET_UP)

    override suspend fun token(): String? = null

    override suspend fun stop(): Unit = Unit
}

internal const val NOT_SET_UP = "Push notifications aren't set up on this build yet."
