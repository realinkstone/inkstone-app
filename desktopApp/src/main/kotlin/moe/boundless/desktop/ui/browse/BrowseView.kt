package moe.boundless.desktop.ui.browse

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.desktop.ui.common.FitSpec
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties

/** How the titles of a catalog are laid out, chosen in the bar above the grid. */
internal enum class BrowseViewMode(
    val label: String,
    val key: String,
    /** The widest a tile gets at the default density, as a share of the reader's grid size. */
    val widthShare: Float,
) {
    Comfortable("Grid", "grid", 1f),
    Compact("Compact", "compact", 0.72f),
    Rows("List", "list", 1f),
    Covers("Covers", "covers", 0.86f),
    ;

    val isRows: Boolean get() = this == Rows
    val showsCaption: Boolean get() = this == Comfortable || this == Compact
}

/** One source's choice: the layout and how large its tiles are (1 is the reader's grid size, more is larger). */
@Immutable
internal data class BrowseViewSetting(
    val mode: BrowseViewMode = BrowseViewMode.Comfortable,
    val density: Float = 1f,
)

internal object BrowseViewRules {
    const val MIN_DENSITY = 0.7f
    const val MAX_DENSITY = 1.5f

    /** The width a tile is meant to have, which the fit rule turns into a column count and a stretch. */
    fun tileWidth(
        setting: BrowseViewSetting,
        gridScale: Float,
    ): Dp = (AdaptiveGrid.TABLET_TILE_WIDTH * gridScale * setting.mode.widthShare * setting.density).dp

    /** The widest and narrowest the rows of the List layout are: a wide window puts two or three titles on a line. */
    private val ROW_SPEC = FitSpec(min = 380.dp, max = 620.dp)

    /** The tiles of a source's grid for [setting]: the rows of the List layout, or covers around [tileWidth], filling the width. */
    fun fitSpec(
        setting: BrowseViewSetting,
        gridScale: Float,
    ): FitSpec = if (setting.mode.isRows) ROW_SPEC else FitSpec.around(tileWidth(setting, gridScale))

    fun encode(setting: BrowseViewSetting): String = "${setting.mode.key},${"%.2f".format(java.util.Locale.ROOT, setting.density)}"

    fun decode(text: String?): BrowseViewSetting {
        val parts = text?.split(',') ?: return BrowseViewSetting()
        val mode = BrowseViewMode.entries.firstOrNull { it.key == parts.getOrNull(0) } ?: BrowseViewMode.Comfortable
        val density = parts.getOrNull(1)?.toFloatOrNull()?.coerceIn(MIN_DENSITY, MAX_DENSITY) ?: 1f
        return BrowseViewSetting(mode, density)
    }

    /**
     * The tile an arrow key moves to from [index] among [count] tiles laid out in [columns]: sideways by one, vertically by a row. The
     * move stops at the ends, and on the last row a step down lands on the last tile, so the arrows never leave the grid.
     */
    fun move(
        index: Int,
        key: Arrow,
        columns: Int,
        count: Int,
    ): Int {
        if (count <= 0) return -1
        val from = index.coerceIn(0, count - 1)
        val cols = maxOf(1, columns)
        return when (key) {
            Arrow.Left -> {
                maxOf(0, from - 1)
            }

            Arrow.Right -> {
                minOf(count - 1, from + 1)
            }

            Arrow.Up -> {
                if (from - cols >= 0) from - cols else from
            }

            Arrow.Down -> {
                if (from + cols <= count - 1) {
                    from + cols
                } else if (from / cols < (count - 1) / cols) {
                    count - 1
                } else {
                    from
                }
            }
        }
    }
}

internal enum class Arrow { Left, Right, Up, Down }

/**
 * The layout every source was last shown in, kept in a small properties file in the data folder so the choice outlives the window.
 * A holder, so the Browse tab and a source's own page see one value. A file that cannot be read or written costs only the choice.
 */
internal class BrowseViewStore(
    private val file: Path?,
) : ViewModel() {
    private val settings = mutableStateMapOf<String, BrowseViewSetting>()

    init {
        val properties = Properties()
        if (file != null) {
            try {
                Files.newBufferedReader(file).use(properties::load)
            } catch (e: java.io.IOException) {
                // No file yet, or an unreadable one: every source starts at the default.
            }
        }
        for (name in properties.stringPropertyNames()) settings[name] = BrowseViewRules.decode(properties.getProperty(name))
    }

    fun of(sourceId: String): BrowseViewSetting = settings[sourceId] ?: BrowseViewSetting()

    /** Takes [setting] for [sourceId] at once; [persist] writes it down too (a slider being dragged does not, until it lets go). */
    fun put(
        sourceId: String,
        setting: BrowseViewSetting,
        persist: Boolean,
    ) {
        settings[sourceId] = setting
        if (persist) save()
    }

    private fun save() {
        val target = file ?: return
        val properties = Properties()
        for ((name, value) in settings) properties.setProperty(name, BrowseViewRules.encode(value))
        try {
            val temporary = target.resolveSibling(target.fileName.toString() + ".tmp")
            Files.newBufferedWriter(temporary).use { properties.store(it, null) }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.io.IOException) {
            // Only a convenience: the next run starts at the default.
        }
    }
}

/** How far ahead of the end the next page is asked for: the shared rule, widened to three rows so a fast wheel never meets the end. */
internal fun prefetchAhead(columns: Int): Int = maxOf(moe.boundless.core.common.NearEnd.THRESHOLD, columns * 3)

/** Whether the last tile on screen is within the prefetch distance of the end of the [count] loaded ones. */
internal fun BrowseViewRules.nearEnd(
    lastVisibleIndex: Int,
    count: Int,
    columns: Int,
): Boolean = count > 0 && lastVisibleIndex >= 0 && lastVisibleIndex >= count - prefetchAhead(columns)
