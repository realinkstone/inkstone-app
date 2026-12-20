package app.inkstone.ui.app

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import app.inkstone.ui.ink.InkIcons
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef

/** The places at the root of the app. The phone's tab bar shows the [onPhoneBar] ones; the rest open from the Library there. */
public enum class InkTab(
    public val label: String,
    public val icon: ImageVector,
    public val onPhoneBar: Boolean = true,
) {
    Library("Library", InkIcons.Library),
    Discover("Discover", InkIcons.Discover),
    Search("Search", InkIcons.Search),
    Updates("Updates", InkIcons.Updates, onPhoneBar = false),
    Upcoming("Upcoming", InkIcons.Upcoming, onPhoneBar = false),
    History("History", InkIcons.History, onPhoneBar = false),
    Extensions("Extensions", InkIcons.Extensions),
    You("Settings", InkIcons.Settings),
}

/** A page pushed over a tab. */
public sealed interface InkPage {
    /**
     * A source's own titles. [genre] is a genre tapped on a title page: the source opens filtered to it. [person] is a cast member
     * tapped on a title page, as the feed id the source gave and the name: the source opens on that person's titles.
     */
    public data class Source(
        val sourceId: String,
        val genre: String? = null,
        val person: Pair<String, String>? = null,
    ) : InkPage

    public data class Series(
        val series: SeriesRef,
    ) : InkPage

    /** An installed extension's own options and Inkstone's switches for it. */
    public data class SourceSettings(
        val sourceId: String,
    ) : InkPage

    public data class Reader(
        val chapter: ChapterRef,
    ) : InkPage

    public data class Catalog(
        val repoUrl: String,
    ) : InkPage

    public data object History : InkPage

    public data class Settings(
        val section: InkSettings,
    ) : InkPage

    public data class Legal(
        val doc: InkLegal,
    ) : InkPage
}

/** The legal pages You lists. Their text lives in LegalPage.kt. */
public enum class InkLegal(
    public val title: String,
    public val note: String,
) {
    Disclaimer("Disclaimer", "What Inkstone is, and what it is not"),
    Copyright("Copyright", "Takedown notices and who to send them to"),
    Terms("Terms of use", "The rules for using the app"),
    Privacy("Privacy", "What stays on your device"),
}

/** The settings pages, in the order You lists them. */
public enum class InkSettings(
    public val title: String,
    public val note: String,
) {
    Appearance("Appearance", "Light, dark or true black"),
    Comics("Comic reader", "Modes, direction, taps and pages"),
    Novels("Novel reader", "Type, spacing, colours and paging"),
    General("Reading", "Chapters, preloading and behaviour"),
    Downloads("Downloads", "Where, how many and what format"),
    Backup("Backup and restore", "Files you keep, on a schedule if you like"),
}

/** How the last move went, so the page change can slide the right way. */
public enum class InkMove { Push, Pop, Tab }

/** The app's navigation: a tab, and a stack of pages over it. Each tab keeps no stack of its own; switching tab clears it. */
@Stable
public class InkNavigator {
    public var tab: InkTab by mutableStateOf(InkTab.Library)
        private set

    public val stack: MutableList<InkPage> = mutableStateListOf()

    public val top: InkPage? get() = stack.lastOrNull()

    /** The last move; read by the page change. */
    public var move: InkMove = InkMove.Tab
        private set

    public fun select(tab: InkTab) {
        move = if (stack.isNotEmpty() && tab == this.tab) InkMove.Pop else InkMove.Tab
        stack.clear()
        this.tab = tab
    }

    public fun push(page: InkPage) {
        if (stack.lastOrNull() == page) return
        move = InkMove.Push
        stack.add(page)
    }

    /** True when there was a page to leave. */
    public fun back(): Boolean {
        if (stack.isEmpty()) {
            if (tab != InkTab.Library) {
                move = InkMove.Tab
                tab = InkTab.Library
                return true
            }
            return false
        }
        move = InkMove.Pop
        stack.removeAt(stack.lastIndex)
        return true
    }
}
