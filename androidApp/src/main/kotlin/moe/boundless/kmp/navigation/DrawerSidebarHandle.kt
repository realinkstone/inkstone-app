package moe.boundless.kmp.navigation

import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * The slid over sidebar as the request effect reaches it: the [DrawerState] that `AppShell` holds for the scaffold, so a request
 * can put the sidebar away while a pushed page covers the tabs and the scaffold is not composed. A sidebar that is closed is left
 * alone, which also keeps a window that never had a drawer from animating a state that has no anchors.
 */
internal class DrawerSidebarHandle(
    private val state: DrawerState,
    private val scope: CoroutineScope,
) : SidebarHandle {
    override fun snapClosed() {
        if (isClosed()) return
        // Started at once, so the sidebar is gone before the next frame.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.snapTo(DrawerValue.Closed) }
    }

    override fun close() {
        if (isClosed()) return
        scope.launch { state.close() }
    }

    private fun isClosed(): Boolean = state.currentValue == DrawerValue.Closed && state.targetValue == DrawerValue.Closed
}
