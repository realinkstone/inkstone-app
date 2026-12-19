package moe.boundless.desktop.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** Where the reader's choices for the sidebar are kept between runs: open or a rail, and how wide the open one is. */
internal interface SidebarStore {
    fun load(): Boolean?

    fun save(rail: Boolean)

    /** The width the reader dragged the open sidebar to, in dp, or null for the stock one. */
    fun loadWidth(): Float? = null

    fun saveWidth(dp: Float) = Unit

    /** Whether the optional Community item shows under the tabs. Off until the reader turns it on. */
    fun loadCommunity(): Boolean = false

    fun saveCommunity(on: Boolean) = Unit

    /** Keeps nothing: the sidebar follows the width of the window. */
    object None : SidebarStore {
        override fun load(): Boolean? = null

        override fun save(rail: Boolean) = Unit
    }

    /** Keeps the choices in a small properties file. A file that cannot be read or written is a quiet no. */
    class File(
        private val path: Path,
    ) : SidebarStore {
        override fun load(): Boolean? = read()?.getProperty(KEY)?.toBooleanStrictOrNull()

        override fun save(rail: Boolean) = write(KEY, rail.toString())

        override fun loadWidth(): Float? = read()?.getProperty(WIDTH_KEY)?.toFloatOrNull()

        override fun saveWidth(dp: Float) = write(WIDTH_KEY, dp.toString())

        override fun loadCommunity(): Boolean = read()?.getProperty(COMMUNITY_KEY)?.toBooleanStrictOrNull() ?: false

        override fun saveCommunity(on: Boolean) = write(COMMUNITY_KEY, on.toString())

        private fun read(): Properties? =
            runCatching {
                if (!Files.exists(path)) return null
                Properties().also { props -> Files.newInputStream(path).use(props::load) }
            }.getOrNull()

        // The other choice is read back first, so saving one never loses the other.
        private fun write(
            key: String,
            value: String,
        ) {
            runCatching {
                val props = read() ?: Properties()
                props.setProperty(key, value)
                Files.newOutputStream(path).use { props.store(it, "Boundless sidebar") }
            }
        }

        private companion object {
            const val KEY = "rail"
            const val WIDTH_KEY = "width"
            const val COMMUNITY_KEY = "community"
        }
    }
}

/** The sidebar choice of the window, so a page can change what the sidebar shows. Null where there is no sidebar. */
internal val LocalSidebarChoice = staticCompositionLocalOf<SidebarChoice?> { null }

/** The sidebar store the window provides. */
internal val LocalSidebarStore = staticCompositionLocalOf<SidebarStore> { SidebarStore.None }

/** What the reader chose for the sidebar: null follows the window, true is the rail, false is the open sidebar. */
@Stable
internal class SidebarChoice(
    private val store: SidebarStore,
) {
    var rail: Boolean? by mutableStateOf(store.load())
        private set

    /** Whether the Community item shows in the sidebar. */
    var community: Boolean by mutableStateOf(store.loadCommunity())
        private set

    fun showCommunity(on: Boolean) {
        community = on
        store.saveCommunity(on)
    }

    /** The width of the open sidebar, between [SidebarMetrics.MIN_OPEN] and [SidebarMetrics.MAX_OPEN]. */
    var width: Dp by mutableStateOf(SidebarMetrics.clampOpen(store.loadWidth()?.dp ?: SidebarMetrics.OPEN))
        private set

    /** Folds an open sidebar to the rail, or opens a rail, for a window [widthDp] wide. The choice is kept. */
    fun toggle(widthDp: Float) {
        val next = !SidebarMetrics.rail(rail, widthDp)
        rail = next
        store.save(next)
    }

    /** Follows the edge of the sidebar while the reader drags it. */
    fun resize(next: Dp) {
        width = SidebarMetrics.clampOpen(next)
    }

    /** The drag ended: the width is kept. */
    fun keepWidth() = store.saveWidth(width.value)
}

@Composable
internal fun rememberSidebarChoice(): SidebarChoice {
    val store = LocalSidebarStore.current
    return remember(store) { SidebarChoice(store) }
}

/** A tab's page arriving: a short fade and a small rise over the backdrop. [animate] false (the first page, Reduce Motion) shows it at once. */
@Composable
internal fun Modifier.tabEnter(animate: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val play = animate && !reduce
    val progress = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (play) progress.animateTo(1f, tween(Motion.TAB_ENTER_MS, easing = Motion.Standard))
    }
    return graphicsLayer {
        val p = progress.value
        if (p < 1f) {
            alpha = p
            translationY = (1f - p) * TAB_RISE_DP * density
        }
    }
}

private const val TAB_RISE_DP = 8f
