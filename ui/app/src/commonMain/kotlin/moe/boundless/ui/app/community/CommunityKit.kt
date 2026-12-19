package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintFonts
import moe.boundless.ui.mint.MintType

/** The dim line under a title: the body face, smaller, in the dim ink. */
internal fun mintNote(fonts: MintFonts): TextStyle = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 18.sp)

/** A round picture of [url], or the first letter of [name] while there is none. */
@Composable
internal fun RoundAvatar(
    url: String?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val cover = LocalCover.current
    Box(modifier.size(size).clip(CircleShape).background(MintColors.Raised), contentAlignment = Alignment.Center) {
        if (url != null) {
            cover(ImageRef(url), false, Modifier.fillMaxSize())
        } else {
            BasicText(
                name.firstOrNull()?.uppercase().orEmpty(),
                style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Bone),
            )
        }
    }
}

/** A quiet line for an empty or failed list: a title and, under it, what to do or why. */
@Composable
internal fun QuietNote(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp)) {
        BasicText(title, style = MintType.title(fonts))
        if (body != null) BasicText(body, Modifier.padding(top = 6.dp), style = mintNote(fonts))
    }
}
