package moe.boundless.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.library.LibraryCard
import moe.boundless.ui.mint.MintColors

/**
 * Draws a cover: each platform gives its own image loader. A [blurred] cover is one the content settings hide, which the loader draws
 * unreadable. The default draws an empty dark tile.
 */
public val LocalCover: ProvidableCompositionLocal<@Composable (ref: ImageRef?, blurred: Boolean, modifier: Modifier) -> Unit> =
    staticCompositionLocalOf { { _, _, modifier -> Box(modifier.background(MintColors.Surface)) } }

/** Calls its action on the system back, or Escape, while it is enabled. Each platform gives its own; the default does nothing. */
public val LocalBackHandler: ProvidableCompositionLocal<@Composable (enabled: Boolean, onBack: () -> Unit) -> Unit> =
    staticCompositionLocalOf { { _, _ -> } }

/** One line of the menu a right click on a title opens: what a person does with one title. */
public class CardMenuEntry(
    public val label: String,
    public val enabled: Boolean = true,
    public val onClick: () -> Unit,
)

/**
 * Wraps each cover or row of the Library, so a platform can add its own handling, such as the desktop's right click menu. [menu] is
 * asked for the lines only when the menu opens. The default shows no menu.
 */
public val LocalLibraryCard: ProvidableCompositionLocal<
    @Composable (card: LibraryCard, menu: () -> List<CardMenuEntry>, content: @Composable () -> Unit) -> Unit,
> = staticCompositionLocalOf { { _, _, content -> content() } }

/**
 * Wraps a row or a card of a list of titles, so a platform can add its own handling, such as the desktop's right click menu. [menu] is
 * asked for the lines only when the menu opens. The default shows no menu.
 */
public val LocalTitleMenu: ProvidableCompositionLocal<
    @Composable (menu: () -> List<CardMenuEntry>, content: @Composable () -> Unit) -> Unit,
> = staticCompositionLocalOf { { _, content -> content() } }

/** Copies a text to the clipboard and says so, or is null where the platform has no copy to offer. */
public val LocalCopyText: ProvidableCompositionLocal<((String) -> Unit)?> = staticCompositionLocalOf { null }

/**
 * Draws the logo of a title, the wordmark a film catalog gives, at the height it is given and as wide as it needs, kept whole. Each
 * platform gives its own image loader; the default is null, and a title with no logo to draw shows its name.
 */
public val LocalLogo: ProvidableCompositionLocal<(@Composable (ref: ImageRef, modifier: Modifier) -> Unit)?> =
    staticCompositionLocalOf { null }
