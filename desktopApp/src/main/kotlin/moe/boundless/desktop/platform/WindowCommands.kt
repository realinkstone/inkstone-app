package moe.boundless.desktop.platform

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * What the parts of the app that live outside the window ask of it: the tray menu and the updater. The window loop in `Main` listens
 * and acts, so a page never holds the application scope.
 */
internal class WindowCommands {
    private val show = MutableSharedFlow<Unit>(extraBufferCapacity = BUFFER)
    private val quit = MutableSharedFlow<Unit>(extraBufferCapacity = BUFFER)
    private val recover = MutableSharedFlow<Unit>(extraBufferCapacity = BUFFER)
    private val rebuild = MutableSharedFlow<Unit>(extraBufferCapacity = BUFFER)

    /** The window stopped drawing after a failure: it is made again, which starts a new composition and a new redraw loop. */
    val rebuildRequests: SharedFlow<Unit> = rebuild.asSharedFlow()

    fun rebuildWindow() {
        rebuild.tryEmit(Unit)
    }

    /** The window should come forward, out of the tray or the taskbar. */
    val showRequests: SharedFlow<Unit> = show.asSharedFlow()

    /** The app should end, whatever is running. */
    val quitRequests: SharedFlow<Unit> = quit.asSharedFlow()

    /** The page in front kept failing: the window goes back to the tab that shows beneath the pushed pages. */
    val recoverRequests: SharedFlow<Unit> = recover.asSharedFlow()

    fun recoverScreen() {
        recover.tryEmit(Unit)
    }

    fun showWindow() {
        show.tryEmit(Unit)
    }

    fun quitApp() {
        quit.tryEmit(Unit)
    }

    private companion object {
        const val BUFFER = 1
    }
}
