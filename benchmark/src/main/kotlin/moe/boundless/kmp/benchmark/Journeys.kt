package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlin.math.abs

// The user journeys the benchmarks and the profile generator share, so the profile covers the code the numbers measure.
// They find nodes by resource id (the test tags) and by a source's name only where the app has no id the run could know.

/** How many flings the scroll journeys make. */
internal const val FLINGS = 10

/** How many pushed pages back can leave before the tabs show: the catalog and the Sources page. */
private const val MAX_BACKS = 3

/** Starts the app from the home screen and waits for its first frame. */
internal fun MacrobenchmarkScope.launchApp() {
    pressHome()
    startActivityAndWait()
}

/** Cold start as the profile sees it: the launch, then the shell's first screen. */
internal fun MacrobenchmarkScope.startupJourney() {
    launchApp()
    device.findTag(Tags.TAB_BROWSE)
}

/**
 * Leaves the chosen source's feed on screen with its first titles loaded. A source that is not installed yet is installed
 * first, from the repository in [arguments]; one that is installed is opened directly, so a repeated iteration spends no
 * time on the repository.
 */
internal fun MacrobenchmarkScope.openSourceFeed(arguments: JourneyArguments) {
    selectTab(Tags.TAB_BROWSE)
    if (device.findSourceTile(arguments.source, Waits.SCREEN_MS) == null) {
        addRepository(arguments.repoUrl)
        installSource(arguments.source)
        returnToTabs()
        selectTab(Tags.TAB_BROWSE)
    }
    val tile =
        device.findSourceTile(arguments.source, Waits.INSTALL_MS)
            ?: throw AssertionError("Browse shows no source for ${arguments.source}")
    tile.click()
    device.requireTag(Tags.BROWSE_GRID, Waits.NETWORK_MS)
    device.requireTagged(Tags.TITLE_CARD_PREFIX, Waits.NETWORK_MS)
}

/** Flings the feed grid [times] times, down. */
internal fun MacrobenchmarkScope.flingGrid(times: Int = FLINGS) {
    repeat(times) {
        // The node is found again each time: loading a page rebuilds the grid and an old reference goes stale.
        val grid = device.requireTag(Tags.BROWSE_GRID)
        // A gesture that starts at the edge is the system's back or home gesture.
        grid.setGestureMargin(device.displayWidth / 5)
        grid.fling(Direction.DOWN)
        device.waitForIdle()
    }
}

/** Opens the first title of the feed and waits until a chapter row shows. */
internal fun MacrobenchmarkScope.openFirstTitle() {
    device.requireTagged(Tags.TITLE_CARD_PREFIX).click()
    device.requireTagged(Tags.CHAPTER_ROW_PREFIX, Waits.NETWORK_MS)
}

private fun MacrobenchmarkScope.selectTab(tag: String) {
    device.requireTag(tag).click()
    device.waitForIdle()
}

// The Sources page and the catalog are pushed over the tabs and cover the bar, so back goes until the Browse tab shows again.
private fun MacrobenchmarkScope.returnToTabs() {
    repeat(MAX_BACKS) {
        if (device.tabsAreSettled()) return
        device.pressBack()
        device.waitForIdle()
    }
    device.requireTag(Tags.TAB_BROWSE)
}

// The bar of a page that is sliding away shows for the length of the slide, so the bar must still be there once the screen is idle.
private fun UiDevice.tabsAreSettled(): Boolean {
    if (findTag(Tags.TAB_BROWSE, Waits.PROBE_MS) == null) return false
    waitForIdle()
    return hasObject(By.res(Tags.TAB_BROWSE))
}

/** The statements of the terms a repository is added under. */
private const val REPO_TERMS_COUNT = 3

private fun MacrobenchmarkScope.addRepository(repoUrl: String) {
    // Sources is a page under More: the More tab, then its row.
    selectTab(Tags.TAB_SETTINGS)
    selectTab(Tags.MORE_SOURCES)
    // The add field sits below the lists on the Sources page, and a lazy list composes only what is on screen.
    val field =
        device.scrollFind(Tags.SOURCES_LIST, Waits.SCREEN_MS) { device.findTag(Tags.ADD_REPO_FIELD, it) }
            ?: throw AssertionError("No node with resource id ${Tags.ADD_REPO_FIELD} in the Sources list")
    field.text = repoUrl
    // The keyboard action of a single line field adds the address and closes the keyboard. Looking for the catalog first
    // means the Add button is pressed only when the action did nothing, and never from under an open keyboard.
    device.pressEnter()
    device.waitForIdle()
    if (device.findTag(Tags.REPO_TERMS_CONFIRM, Waits.KEYBOARD_ACTION_MS) == null) {
        device.requireTag(Tags.ADD_REPO_BUTTON).click()
    }
    // The terms come first: every statement is ticked, then the repository is added.
    device.requireTag(Tags.REPO_TERMS_CONFIRM, Waits.SCREEN_MS)
    for (index in 0 until REPO_TERMS_COUNT) device.requireTag("${Tags.REPO_TERMS_CHECK_PREFIX}$index").click()
    device.requireTag(Tags.REPO_TERMS_CONFIRM).click()
    device.requireTag(Tags.CATALOG_LIST, Waits.NETWORK_MS)
}

/** Presses Install on the chosen source's catalog row and waits for the button to go: the install has begun. */
private fun MacrobenchmarkScope.installSource(source: SourceChoice) {
    val button = device.findInstallButton(source)
    val id = button.resourceName
    button.click()
    // The install runs in the background of the catalog screen and the Browse tab shows when it ends, so this wait is
    // short whether the tag goes at once or stays on a progress indicator.
    device.wait(Until.gone(By.res(id)), Waits.SCREEN_MS)
}

private fun UiDevice.findSourceTile(
    source: SourceChoice,
    timeoutMs: Long,
): UiObject2? =
    when (source) {
        SourceChoice.First -> findTagged(Tags.BROWSE_SOURCE_PREFIX, timeoutMs)
        is SourceChoice.Named -> wait(Until.findObject(By.textContains(source.name)), timeoutMs)
    }

private fun UiDevice.findInstallButton(source: SourceChoice): UiObject2 =
    when (source) {
        SourceChoice.First -> {
            requireTagged(Tags.INSTALL_PREFIX, Waits.NETWORK_MS)
        }

        is SourceChoice.Named -> {
            // The catalog is sorted and can list thousands of sources, so the name may be far down.
            val label =
                scrollFind(Tags.CATALOG_LIST, Waits.NETWORK_MS) { wait(Until.findObject(By.textContains(source.name)), it) }
                    ?: throw AssertionError("The catalog lists no source whose name contains ${source.name}")
            buttonOfRow(label)
        }
    }

// Rows are stacked, so the install button at the height of the name is the row's own. A wrong pick fails loudly later,
// because the Browse tab then never shows the named source.
private fun UiDevice.buttonOfRow(label: UiObject2): UiObject2 =
    allTagged(Tags.INSTALL_PREFIX).minByOrNull { abs(it.visibleCenter.y - label.visibleCenter.y) }
        ?: throw AssertionError("The row of ${label.text.orEmpty()} has no install button")
