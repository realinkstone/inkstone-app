package moe.boundless.desktop.platform

import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties

/** Where the window was the last time: the size and place of its normal state, and whether it was maximized. */
internal data class SavedWindow(
    val width: Float,
    val height: Float,
    val x: Float?,
    val y: Float?,
    val maximized: Boolean,
)

/**
 * Keeps the window's size and place between runs, in a small properties file in the data folder. A saved place that no screen shows
 * any more (a monitor that was unplugged) is dropped, so the window never opens out of reach.
 */
internal object WindowMemory {
    private const val MIN_WIDTH = 480f
    private const val MIN_HEIGHT = 360f

    fun load(file: Path): SavedWindow? {
        val properties = Properties()
        try {
            Files.newBufferedReader(file).use(properties::load)
        } catch (e: java.io.IOException) {
            return null
        }
        val width = properties.getProperty("width")?.toFloatOrNull() ?: return null
        val height = properties.getProperty("height")?.toFloatOrNull() ?: return null
        val x = properties.getProperty("x")?.toFloatOrNull()
        val y = properties.getProperty("y")?.toFloatOrNull()
        val wanted = width.coerceAtLeast(MIN_WIDTH) to height.coerceAtLeast(MIN_HEIGHT)
        val place = if (x != null && y != null && onSomeScreen(x, y, wanted.first, wanted.second)) x to y else null
        val size = fitToScreen(wanted.first, wanted.second, place?.first, place?.second, workAreas())
        return SavedWindow(size.first, size.second, place?.first, place?.second, properties.getProperty("maximized") == "true")
    }

    fun save(
        file: Path,
        window: SavedWindow,
    ) {
        val properties = Properties()
        properties.setProperty("width", window.width.toString())
        properties.setProperty("height", window.height.toString())
        window.x?.let { properties.setProperty("x", it.toString()) }
        window.y?.let { properties.setProperty("y", it.toString()) }
        properties.setProperty("maximized", window.maximized.toString())
        try {
            val temporary = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.newBufferedWriter(temporary).use { properties.store(it, null) }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.io.IOException) {
            // Only a convenience: losing a write means the window opens at its default size once.
        }
    }

    /** The usable area (without the taskbar) of every screen, or none when there is no display. */
    private fun workAreas(): List<Rectangle> {
        if (GraphicsEnvironment.isHeadless()) return emptyList()
        val toolkit = java.awt.Toolkit.getDefaultToolkit()
        return GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map {
            val bounds = it.defaultConfiguration.bounds
            val insets = toolkit.getScreenInsets(it.defaultConfiguration)
            Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                bounds.width - insets.left - insets.right,
                bounds.height - insets.top - insets.bottom,
            )
        }
    }

    /**
     * The size cut down to the work area of the screen at ([x], [y]), (the one under its top left corner) or of the first screen when the place is not known, so a size
     * saved on a large monitor never opens bigger than the screen it lands on. The minimum size wins over a tiny screen.
     */
    internal fun fitToScreen(
        width: Float,
        height: Float,
        x: Float?,
        y: Float?,
        areas: List<Rectangle>,
    ): Pair<Float, Float> {
        val area =
            if (x == null || y == null) {
                areas.firstOrNull()
            } else {
                val strip = Rectangle(x.toInt(), y.toInt(), width.toInt().coerceAtLeast(1), TITLE_STRIP)
                // The screen under the top left corner, else the one that shows most of the title strip.
                areas.firstOrNull { it.contains(x.toInt(), y.toInt()) }
                    ?: areas.maxByOrNull { it.intersection(strip).let { hit -> if (hit.isEmpty) 0 else hit.width * hit.height } }
            } ?: return width to height
        return width.coerceAtMost(area.width.toFloat()).coerceAtLeast(MIN_WIDTH) to
            height.coerceAtMost(area.height.toFloat()).coerceAtLeast(MIN_HEIGHT)
    }

    /** Whether the window's title strip would land on a screen: enough of it must be inside one to grab and drag. */
    private fun onSomeScreen(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ): Boolean {
        if (GraphicsEnvironment.isHeadless()) return true
        val strip = Rectangle(x.toInt(), y.toInt(), width.toInt().coerceAtLeast(1), TITLE_STRIP.coerceAtMost(height.toInt()))
        return GraphicsEnvironment
            .getLocalGraphicsEnvironment()
            .screenDevices
            .any {
                it.defaultConfiguration.bounds
                    .intersection(strip)
                    .let { hit -> hit.width >= GRAB_WIDTH && hit.height > 0 }
            }
    }

    private const val TITLE_STRIP = 40
    private const val GRAB_WIDTH = 120
}
