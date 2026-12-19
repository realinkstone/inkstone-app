package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.ui.theme.PreviewLooks

/** The tile of [BrandMark]: its corner is 22 percent of its side, as on the site and the boot splash. A test pins it. */
internal object BrandMarks {
    /** The corner radius of the tile, as a fraction of its side. */
    const val CORNER_FRACTION = 0.22f

    /** The corner radius for a tile of [side]. */
    fun cornerRadius(
        side: Float,
        fraction: Float = CORNER_FRACTION,
    ): Float = side * fraction
}

/**
 * The Boundless mark: the logo, the app icon's own art ([brandArt]), on a tile with its corners rounded [cornerFraction] of its side.
 * The mark is decorative, so a screen reader skips it.
 */
@Composable
internal fun BrandMark(
    size: Dp,
    modifier: Modifier = Modifier,
    cornerFraction: Float = BrandMarks.CORNER_FRACTION,
) {
    Image(
        painter = brandArt(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(RoundedCornerShape(size * cornerFraction)),
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun BrandMarkPreview() =
    PreviewLooks {
        Row(Modifier.padding(24.dp)) {
            BrandMark(size = 28.dp)
            BrandMark(size = 44.dp, modifier = Modifier.padding(start = 16.dp))
            BrandMark(size = 96.dp, modifier = Modifier.padding(start = 16.dp))
        }
    }
