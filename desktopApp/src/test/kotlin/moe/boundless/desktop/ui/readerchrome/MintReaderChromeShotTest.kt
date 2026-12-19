package moe.boundless.desktop.ui.readerchrome

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.desktop.ui.shot
import moe.boundless.ui.app.reader.MintReaderChrome
import moe.boundless.ui.app.reader.ReaderChromeModel
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import java.io.File
import kotlin.test.Test

private val page =
    System.getenv("MINT_SHOT_COVER")?.let { File(it) }?.takeIf { it.isFile }?.let {
        org.jetbrains.skia.Image
            .makeFromEncoded(it.readBytes())
            .toComposeImageBitmap()
    }

/** The Mint reader controls over a comic page and over novel text, shown and hidden, for a person to look at. */
@OptIn(ExperimentalTestApi::class)
class MintReaderChromeShotTest {
    private val comic =
        ReaderChromeModel("The Mermaid's Tale", "Chapter 11", page = 12, pages = 38, novel = false, clock = "21:04", battery = 84)
    private val novel =
        ReaderChromeModel(
            "The Lighthouse Keeper's Daughter",
            "Chapter 4",
            page = 9,
            pages = 22,
            novel = true,
            bookmarked = true,
            timeLeft = "6 min left",
            clock = "21:04",
            battery = 84,
        )

    @Test
    fun `the mint reader chrome`() =
        runComposeUiTest {
            var model by mutableStateOf(comic)
            var shown by mutableStateOf(true)
            setContent {
                MintTheme {
                    Box(Modifier.size(402.dp, 760.dp).background(MintColors.Page)) {
                        if (model.novel) {
                            Column(
                                Modifier.padding(horizontal = 26.dp, vertical = 90.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                repeat(4) {
                                    BasicText(
                                        "The lamp turned once more over the black water, and Mara counted the seconds " +
                                            "the way her father had " +
                                            "taught her, lips moving, until the light came round again and found the boat still there.",
                                        style = TextStyle(color = Color(0xFFD8D3C7), fontSize = 18.sp, lineHeight = 29.sp),
                                    )
                                }
                            }
                        } else {
                            val picture = page
                            if (picture != null) {
                                Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFE9E2D2), Color(0xFF8DA3C9)))))
                            }
                        }
                        MintReaderChrome(model, shown, {}, contentPadding = PaddingValues(top = 54.dp, bottom = 30.dp))
                    }
                }
            }
            waitForIdle()
            shot("mint-reader-chrome-comic")
            shown = false
            waitForIdle()
            shot("mint-reader-chrome-comic-hidden")
            model = novel
            shown = true
            waitForIdle()
            mainClock.advanceTimeBy(1_000)
            shot("mint-reader-chrome-novel")
        }
}
