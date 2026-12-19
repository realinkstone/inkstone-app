package moe.boundless.kmp.benchmark

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/** How long a journey waits for something to show, by what it waits for. */
internal object Waits {
    /** A screen the app already has the data for. */
    const val SCREEN_MS = 10_000L

    /** Anything that needs a network answer: a manifest, a feed page, a chapter list. */
    const val NETWORK_MS = 60_000L

    /** An install: the download, the check and the write. */
    const val INSTALL_MS = 120_000L

    /** Time to see whether the keyboard action alone added the repository. */
    const val KEYBOARD_ACTION_MS = 3_000L

    /** A look at rows that are already on screen, after a fling. */
    const val PROBE_MS = 2_000L
}

/** How many flings a search down a list makes before it gives up. */
private const val MAX_FLINGS = 40

/** The node with this resource id, or null when it does not show within [timeoutMs]. */
internal fun UiDevice.findTag(
    tag: String,
    timeoutMs: Long = Waits.SCREEN_MS,
): UiObject2? = wait(Until.findObject(By.res(tag)), timeoutMs)

/** The node with this resource id, or a failure that names it, so a changed tag is found at once. */
internal fun UiDevice.requireTag(
    tag: String,
    timeoutMs: Long = Waits.SCREEN_MS,
): UiObject2 = findTag(tag, timeoutMs) ?: throw AssertionError("No node with resource id $tag after $timeoutMs ms")

/** The first node whose resource id starts with [prefix], or null when none shows within [timeoutMs]. */
internal fun UiDevice.findTagged(
    prefix: String,
    timeoutMs: Long = Waits.SCREEN_MS,
): UiObject2? = wait(Until.findObject(By.res(prefixPattern(prefix))), timeoutMs)

/** Like [findTagged], but a failure that names the prefix when nothing shows. */
internal fun UiDevice.requireTagged(
    prefix: String,
    timeoutMs: Long = Waits.SCREEN_MS,
): UiObject2 = findTagged(prefix, timeoutMs) ?: throw AssertionError("No node with a resource id starting $prefix after $timeoutMs ms")

/** Every node whose resource id starts with [prefix], right now. */
internal fun UiDevice.allTagged(prefix: String): List<UiObject2> = findObjects(By.res(prefixPattern(prefix)))

/**
 * Looks for something in a lazy list, which composes only the rows on screen. [find] gets how long it may wait: [firstWaitMs]
 * for the rows on screen now (a screen that is still loading needs a long one) and a short probe after each fling down.
 * Null when the list ends first or the flings run out.
 */
internal fun <T : Any> UiDevice.scrollFind(
    listTag: String,
    firstWaitMs: Long,
    find: (timeoutMs: Long) -> T?,
): T? {
    find(firstWaitMs)?.let { return it }
    repeat(MAX_FLINGS) {
        val list = findTag(listTag) ?: return null
        // A gesture that starts at the edge is the system's back or home gesture.
        list.setGestureMargin(displayWidth / 5)
        val canScrollMore = list.fling(Direction.DOWN)
        waitForIdle()
        find(Waits.PROBE_MS)?.let { return it }
        if (!canScrollMore) return null
    }
    return null
}

// By.res(Pattern) must match the whole id.
private fun prefixPattern(prefix: String): Pattern = Pattern.compile(Pattern.quote(prefix) + ".+")
