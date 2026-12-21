package app.inkstone.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.update.AppUpdates
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.ink.face.InkFaceCover
import moe.boundless.core.common.NavRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.settings.ReadingSettingsKind

/**
 * What each platform gives the Inkstone screens: its image loader, its back gesture, its reader engine and a way to open links.
 * Everything else, the screens and their look, is Inkstone's own and shared.
 */
public interface InkstoneHost {
    /** Draws a cover or icon; [blurred] for one the content settings hide. */
    @Composable
    public fun Image(
        ref: ImageRef?,
        blurred: Boolean,
        modifier: Modifier,
    )

    /** A title's logo: a transparent picture drawn whole, never cropped, with nothing behind it, against the start edge. */
    @Composable
    public fun Logo(
        ref: ImageRef,
        modifier: Modifier,
    ) {
        Image(ref, false, modifier)
    }

    /** Calls [onBack] on the system back (or Escape) while [enabled]. */
    @Composable
    public fun BackHandler(
        enabled: Boolean,
        onBack: () -> Unit,
    )

    /** The reading engine of the platform, opened full screen at [chapter]. [onClose] leaves it. */
    @Composable
    public fun Reader(
        chapter: ChapterRef,
        onClose: () -> Unit,
        onSettings: (ReadingSettingsKind) -> Unit,
    )

    public fun openUrl(url: String)

    /**
     * A file chooser: the returned function opens it, and [onPicked] gets a readable path to a private copy of the chosen file
     * (a backup to restore). The default chooses nothing.
     */
    @Composable
    public fun rememberFileChooser(onPicked: (String) -> Unit): () -> Unit = {}

    /** Hands the file at [path] to the system's share or save sheet, named [name] (a backup just written). */
    public fun shareFile(
        path: String,
        name: String,
    ) {}

    /** The places downloads may live on this device, as (path, label, note), the app's own storage first. */
    public fun downloadPlaces(): List<DownloadPlace> = emptyList()

    /** Bytes of pictures and pages kept so they open faster, which can be thrown away. Null where there is no such cache. */
    public suspend fun cacheBytes(): Long? = null

    /** Throws that cache away. Downloads, the library and settings stay. */
    public suspend fun clearCache() {}

    /** The platform's video player for the watch screen, kept for as long as the screen is, or null where video does not play yet. */
    @Composable
    public fun rememberVideo(): InkVideo? = null

    /** The window's full screen switch where there is one, as whether it is on and the way to flip it. Null on phones. */
    @Composable
    public fun fullscreenSwitch(): Pair<Boolean, () -> Unit>? = null

    /**
     * Draws [video]'s picture and its subtitles, scaled to fit, or with [fill] to cover the whole screen and trim what runs over.
     * The platform also turns the screen and hides the system bars.
     */
    @Composable
    public fun VideoSurface(
        video: InkVideo,
        modifier: Modifier,
        fill: Boolean = false,
    ) {}

    /**
     * Lets [video] go on in a small window over other apps when the viewer leaves the app while it [playing]. Returns true while the
     * screen is that small window, so the player draws the picture alone. False where the platform has none, or draws its own.
     */
    @Composable
    public fun pictureInPicture(
        video: InkVideo,
        playing: Boolean,
    ): Boolean = false

    /** The version this build is, as shown in About. */
    public fun appVersion(): String? = null

    /** Inkstone's own updates on this device, or null where the app does not update itself (iOS, a store build, a run from source). */
    public fun appUpdates(): AppUpdates? = null
}

/** How far subtitles rise while the player's controls cover the foot of the picture. The player sets it; hosts read it. */
public val LocalCaptionLift: ProvidableCompositionLocal<Dp> = compositionLocalOf { 0.dp }

/** A place downloads may live: its [path], what to call it, and a word on what happens to it. */
public data class DownloadPlace(
    val path: String,
    val label: String,
    val note: String,
)

public val LocalInkstoneHost: ProvidableCompositionLocal<InkstoneHost> =
    staticCompositionLocalOf { error("InkstoneApp needs an InkstoneHost") }

/** Performs a view model's one-shot navigation request once, then tells it the request was handled. */
@Composable
internal fun <D : Any> NavEffect(
    request: NavRequest<D>?,
    onHandled: (Long) -> Unit,
    perform: (D) -> Unit,
) {
    LaunchedEffect(request?.id) {
        val r = request ?: return@LaunchedEffect
        perform(r.destination)
        onHandled(r.id)
    }
}

/**
 * A cover cropped so the faces on it stay in view: the hero, cards and the title page use it. [clear] is the part of the box,
 * from its top, that no words or fades cover, so the face is framed there. With [showWhole] off a small cover in a wide box
 * is still cropped to fill, instead of standing whole at the side over a glow.
 */
@Composable
public fun InkstoneHost.FaceCover(
    ref: ImageRef?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
    clear: ClosedFloatingPointRange<Float> = 0f..1f,
    showWhole: Boolean = true,
) {
    InkFaceCover(
        key = ref?.url,
        blurred = blurred,
        modifier = modifier,
        group = ref?.sourceId,
        clear = clear,
        showWhole = showWhole,
    ) { placed ->
        Image(ref, blurred, placed)
    }
}
