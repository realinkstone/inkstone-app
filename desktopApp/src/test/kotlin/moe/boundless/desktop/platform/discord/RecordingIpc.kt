package moe.boundless.desktop.platform.discord

import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.feature.shell.presence.DiscordIpc
import java.util.concurrent.CopyOnWriteArrayList

/** What the wire was told, in order: a card, or null for a clear. */
internal class RecordingIpc : DiscordIpc {
    val calls = CopyOnWriteArrayList<DiscordActivity?>()

    override suspend fun setActivity(activity: DiscordActivity) {
        calls += activity
    }

    override suspend fun clearActivity() {
        calls += null
    }

    val last: DiscordActivity? get() = calls.lastOrNull()

    fun await(condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + AWAIT_NANOS
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return condition()
    }

    private companion object {
        const val AWAIT_NANOS = 15_000_000_000L
        const val POLL_MILLIS = 20L
    }
}
