package moe.boundless.core.model.design

/**
 * The look choices the user makes, field for field the Flutter `app_theme_store_v1` document so a Flutter backup restores the
 * look. The other fields of that document are kept by the store and not read here.
 */
public data class AppearanceSettings(
    /** The accent id as stored. Unknown ids resolve to Default and are kept; Wallpaper stays chosen with no seed. */
    public val accentId: String = AccentPalettes.DEFAULT_ID,
    /** Which display appearance to use. */
    public val mode: AppearanceMode = AppearanceMode.Default,
    /** Normal or Liquid Glass. */
    public val finish: ChromeFinish = ChromeFinish.Default,
    /** Turns off the ambient backdrop and Apple glass, and holds other decoration down. */
    public val reduceVisualEffects: Boolean = false,
    /** The interface typeface. */
    public val uiFont: UiFont = UiFont.Default,
    /** How a source's catalog is laid out in Browse. */
    public val browseLayout: BrowseLayout = BrowseLayout.Default,
    /** Which side of Browse opens first. */
    public val browseStart: BrowseStart = BrowseStart.Default,
    /** Whether Browse offers the merged All Sources page at all. */
    public val showAllSources: Boolean = true,
    /** Whether the app reads every page of the sources' lists in the background, while open, to fill the merged catalogue. */
    public val buildWholeCatalogue: Boolean = true,
    /** Whether the series page tints itself from the cover. */
    public val dynamicCoverAccentEnabled: Boolean = true,
    /** Whether the loading card flips onto the app at launch, rather than fading into it. */
    public val launchFlip: Boolean = true,
    /** What sits behind the app: the plain page, or artwork from the library. */
    public val backgroundStyle: BackgroundStyle = BackgroundStyle.Default,
    /** Which title the artwork is the cover of. */
    public val artworkSource: ArtworkSource = ArtworkSource.Default,
    /** How opaque the artwork is, 0 to 100 in steps of 5. */
    public val artworkOpacity: Int = ARTWORK_OPACITY_DEFAULT,
    /** How strong the dark wash over the artwork is, 0 to 100 in steps of 5. */
    public val artworkOverlay: Int = ARTWORK_OVERLAY_DEFAULT,
    /** How much the artwork is blurred, 0 to 100 in steps of 5. */
    public val artworkBlur: Int = ARTWORK_BLUR_DEFAULT,
    /** The in app text size factor. Stored only: the OS text scale rules. Use [normalized] after copying a raw value in. */
    public val uiTextScale: Double = TEXT_SCALE_DEFAULT,
    /** The last OS accent color as ARGB, cached so the first frame needs no platform call, or null. */
    public val systemAccentSeed: Int? = null,
    /** Whether a tapped cover flies into its page. Held off while effects are reduced. */
    public val coverFlyEnabled: Boolean = true,
    /** How heavy spinners and progress bars are drawn. */
    public val progressWeight: ProgressWeight = ProgressWeight.Regular,
    /** Plain lines or a moving wave for progress. */
    public val progressStyle: ProgressStyle = ProgressStyle.Standard,
    /** What the merged All Sources page shows and how it looks. */
    public val catalogue: CatalogueLayout = CatalogueLayout.Default,
    /** Whether the big page names at the top of the tabs are left out, so the page opens as it looks once scrolled a little. */
    public val compactTops: Boolean = false,
) {
    /** These settings with [uiTextScale] clamped to 0.85 to 1.30 and snapped to 0.05 steps, and the artwork levels to steps of 5. */
    public fun normalized(): AppearanceSettings =
        copy(
            uiTextScale = normalizeUiTextScale(uiTextScale),
            artworkOpacity = normalizeArtworkLevel(artworkOpacity),
            artworkOverlay = normalizeArtworkLevel(artworkOverlay),
            artworkBlur = normalizeArtworkLevel(artworkBlur),
            catalogue = catalogue.normalized(),
        )
}
