package moe.boundless.feature.settings.appearance

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.UiFont
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.core.model.navigation.NavLayout

/**
 * Everything the Appearance page shows. [settings] is what the reader chose and [look] is what the app draws now; they differ
 * when a choice cannot show, such as Liquid Glass on an OS without it.
 */
public data class AppearanceUiState(
    /** The stored choices. */
    val settings: AppearanceSettings = AppearanceSettings(),
    /** The look the app draws with, for the live preview card. */
    val look: ResolvedLook = ResolvedLook.Default,
    /** Whether the Wallpaper swatch is offered: Android and Mac, and only with a system color. */
    val wallpaperOffered: Boolean = false,
    /** Whether Liquid Glass can show here. False on an Apple OS older than 26, where the page says "Requires iOS 26 or macOS 26". */
    val liquidGlassSupported: Boolean = true,
    /**
     * The reason a chosen Liquid Glass still shows as Normal on an OS that has glass: Reduce Visual Effects, Low Power Mode, a hot
     * device or the OS's Reduce Transparency holds it off. The page can say so instead of leaving the choice looking broken.
     */
    val glassHeldOff: Boolean = false,
    /** The phone's tab bar look. */
    val navBarStyle: NavBarStyle = NavBarStyle.Default,
    /** The tabs the phone's bar draws, in order, so the bar previews show the reader's own bar. */
    val barTabs: List<AppTab> = NavLayout().barTabs(),
    /** Whether the stored settings have been read; until then the page shows defaults. */
    val isLoaded: Boolean = false,
    /** A notice for the reader, such as a setting that could not be saved. The view shows it once, then sends MessageShown. */
    val message: UserMessage? = null,
)

/** What the reader can do on the Appearance page. Each one stores its setting and the whole app restyles at once. */
public sealed interface AppearanceEvent {
    /** Picks the accent stored under [accentId]. An id this build does not offer, such as Wallpaper without a system color, is ignored. */
    public data class SetAccent(
        val accentId: String,
    ) : AppearanceEvent

    /** Picks System, Light, Dark or AMOLED. */
    public data class SetDisplayMode(
        val mode: AppearanceMode,
    ) : AppearanceEvent

    /**
     * Picks Normal or Liquid Glass. Liquid Glass is stored even where the OS cannot show it, and the look stays Normal until
     * it can, so a restore or an OS update brings it back.
     */
    public data class SetLook(
        val finish: ChromeFinish,
    ) : AppearanceEvent

    /** Turns Reduce Visual Effects on or off. */
    public data class SetReduceEffects(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Picks how a source's catalog is laid out in Browse. */
    public data class SetBrowseLayout(
        val layout: BrowseLayout,
    ) : AppearanceEvent

    /** Picks which side of Browse opens first. */
    public data class SetBrowseStart(
        val start: BrowseStart,
    ) : AppearanceEvent

    /** Shows or hides the merged All Sources page of Browse. */
    public data class SetShowAllSources(
        val shown: Boolean,
    ) : AppearanceEvent

    /** Shows or hides a row of the All Sources page. The last row shown stays. */
    public data class SetCatalogueRow(
        val row: CatalogueRow,
        val shown: Boolean,
    ) : AppearanceEvent

    /** Picks how many genre rows the All Sources page holds. */
    public data class SetCatalogueGenreRows(
        val count: Int,
    ) : AppearanceEvent

    /** Picks how many titles a row of the All Sources page holds. */
    public data class SetCatalogueRowSize(
        val count: Int,
    ) : AppearanceEvent

    /** Picks the size of the covers of the All Sources rows. */
    public data class SetCatalogueCoverSize(
        val size: CatalogueCoverSize,
    ) : AppearanceEvent

    /** Shows or hides the "in N sources" mark on the cards. */
    public data class SetCatalogueSourceBadge(
        val shown: Boolean,
    ) : AppearanceEvent

    /** Turns the matching of alternate titles from the title databases on or off. */
    public data class SetCatalogueAltTitles(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Picks how strong the progressive blur at the edges of the All Sources page is. */
    public data class SetCatalogueEdgeBlur(
        val blur: CatalogueEdgeBlur,
    ) : AppearanceEvent

    /** Picks the phone's tab bar look. */
    public data class SetNavBarStyle(
        val style: NavBarStyle,
    ) : AppearanceEvent

    /** Picks the interface typeface. */
    public data class SetFont(
        val font: UiFont,
    ) : AppearanceEvent

    /** Turns the series page tint from the cover on or off. */
    public data class SetDynamicCoverAccent(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Turns the launch flip on or off: the loading card flipping onto the app, or fading into it. */
    public data class SetLaunchFlip(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Turns compact page heads on or off: the big name at the top of each tab left out, the small one in the bar kept. */
    public data class SetCompactTops(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Sets how large the interface text is drawn; the value is clamped to 0.85 to 1.30 and snapped to steps of 0.05. */
    public data class SetTextScale(
        val scale: Double,
    ) : AppearanceEvent

    /** Turns the cover fly animation on or off: a tapped cover flying into its page. */
    public data class SetCoverFly(
        val enabled: Boolean,
    ) : AppearanceEvent

    /** Picks how heavy spinners and progress bars are drawn. */
    public data class SetProgressWeight(
        val weight: ProgressWeight,
    ) : AppearanceEvent

    /** Picks plain lines or a moving wave for progress. */
    public data class SetProgressStyle(
        val style: ProgressStyle,
    ) : AppearanceEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : AppearanceEvent
}
