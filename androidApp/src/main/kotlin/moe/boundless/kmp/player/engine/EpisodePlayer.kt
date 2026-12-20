package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The player the media session and the controls hold: the Cast aware player with next and previous that mean the next and previous
 * episode. An episode is its own media item, so the player alone has no next; [hooks] answers for it. The notification and the lock
 * screen show the buttons only while an episode follows or precedes.
 */
@OptIn(UnstableApi::class)
internal class EpisodePlayer(
    player: Player,
) : ForwardingPlayer(player) {
    /** What the episode list answers. */
    interface Hooks {
        fun hasNext(): Boolean

        fun hasPrevious(): Boolean

        fun next()

        fun previous()
    }

    @Volatile var hooks: Hooks? = null
    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    override fun addListener(listener: Player.Listener) {
        listeners += listener
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners -= listener
        super.removeListener(listener)
    }

    override fun getAvailableCommands(): Player.Commands {
        // Each command is named at its call, which is what lint can follow; an array of them it cannot, and reports a wrong constant.
        val builder = super.getAvailableCommands().buildUpon()
        if (hooks?.hasNext() == true) {
            builder.add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        } else {
            builder.remove(Player.COMMAND_SEEK_TO_NEXT).remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (hooks?.hasPrevious() == true) {
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        } else {
            builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS).remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        return builder.build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun hasNextMediaItem(): Boolean = hooks?.hasNext() == true

    override fun hasPreviousMediaItem(): Boolean = hooks?.hasPrevious() == true

    override fun seekToNext() {
        hooks?.next()
    }

    override fun seekToNextMediaItem() {
        hooks?.next()
    }

    override fun seekToPrevious() {
        if (currentPosition > RESTART_MS) seekTo(0) else hooks?.previous()
    }

    override fun seekToPreviousMediaItem() {
        hooks?.previous()
    }

    /** Tells the listeners (the media session) that the buttons changed, after the episode list or the episode did. */
    fun refreshCommands() {
        val commands = availableCommands
        listeners.forEach { it.onAvailableCommandsChanged(commands) }
    }

    private companion object {
        const val RESTART_MS = 3_000L
    }
}
