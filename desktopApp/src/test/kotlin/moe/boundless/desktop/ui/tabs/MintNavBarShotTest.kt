package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shot
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.library.LibraryScreen
import moe.boundless.ui.mint.MintBarItem
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintGlyph
import moe.boundless.ui.mint.MintGlyphs
import moe.boundless.ui.mint.MintNavBar
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.mint.MintTheme
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.footprintDp
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.Image as SkiaImage

/**
 * Every Mint tab bar under the Library at phone size, side by side, into `build/ui-shots`, for a person to pick from. A cover at the
 * path in `MINT_ART` stands in for every title; without it the covers are flat tiles.
 */
@OptIn(ExperimentalTestApi::class)
class MintNavBarShotTest {
    private val items =
        listOf(
            MintBarItem("library", "Library", icon = { MintGlyph(MintGlyphs.Library, it) }),
            MintBarItem("browse", "Browse", icon = { MintGlyph(MintGlyphs.Browse, it) }),
            MintBarItem("search", "Search", icon = { MintGlyph(MintGlyphs.Search, it) }),
            MintBarItem("updates", "Updates", dot = true, icon = { MintGlyph(MintGlyphs.Updates, it) }),
            MintBarItem("more", "More", icon = { MintGlyph(MintGlyphs.More, it) }),
        )

    @Test
    fun `every bar under the library`() =
        runSkikoComposeUiTest(Size(2110f, 900f)) {
            val art =
                System
                    .getenv("MINT_ART")
                    ?.let(::File)
                    ?.takeIf { it.exists() }
                    ?.readBytes()
            setContent {
                MintTheme {
                    ArtCovers(art?.let { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }) {
                        Row(
                            Modifier.fillMaxSize().background(MintColors.Ink).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MintNavStyle.entries.forEach { style -> Phone(style, "library") }
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-navbars")
            setContent {
                MintTheme {
                    ArtCovers(art?.let { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }) {
                        Row(
                            Modifier.fillMaxSize().background(MintColors.Ink).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MintNavStyle.entries.forEach { style -> Phone(style, "search") }
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-navbars-search")
        }

    @Composable
    private fun Phone(
        style: MintNavStyle,
        current: String,
    ) {
        Column(Modifier.size(402.dp, 880.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MonoLabel(style.name, color = MintColors.Bone)
            Box(Modifier.fillMaxWidth().height(854.dp).background(MintColors.Page)) {
                val inset = 20.dp
                LibraryScreen(
                    state = MintLibraryFixtures.ready(),
                    onEvent = {},
                    onOpenBrowse = {},
                    onOpenLocalFiles = {},
                    contentPadding = PaddingValues(top = 54.dp, bottom = style.footprintDp().dp + inset),
                    pullToRefresh = false,
                    animate = false,
                )
                MintNavBar(style, items, current, {}, Modifier.align(Alignment.BottomCenter), inset = inset)
            }
        }
    }

    @Composable
    private fun ArtCovers(
        art: ImageBitmap?,
        content: @Composable () -> Unit,
    ) {
        val fallback = remember { MintColors.Surface }
        CompositionLocalProvider(
            LocalCover provides { _, _, modifier ->
                Box(modifier.background(fallback)) {
                    if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            },
            content = content,
        )
    }
}
