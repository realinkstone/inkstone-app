package moe.boundless.kmp.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val BOOK =
    "M 12 18.07 C 9.53 16.27 5.25 15.6 2.1 16.5 C 2.1 13.2 2.1 9.9 2.1 6.6 C 5.25 5.92 9.3 6.38 12 9.07 " +
        "C 14.7 6.38 18.75 5.92 21.9 6.6 C 21.9 9.9 21.9 13.2 21.9 16.5 C 18.75 15.6 14.47 16.27 12 18.07 Z"
private const val SPINE_GAP = "M 11.69 9.75 H 12.32 V 17.18 H 11.69 Z"
private const val SPINE_LINE = "M 12 9.75 V 17.18"

private fun book(name: String) =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)

/** The Library tab icon while the tab is shown: the app icon's open book, solid, with the spine cut out. */
internal val LibraryGlyphFilled: ImageVector by lazy {
    book("LibraryGlyphFilled")
        .addPath(pathData = addPathNodes("$BOOK $SPINE_GAP"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        .build()
}

/** The Library tab icon otherwise: the same book as a line drawing. */
internal val LibraryGlyphOutline: ImageVector by lazy {
    book("LibraryGlyphOutline")
        .addPath(
            pathData = addPathNodes("$BOOK $SPINE_LINE"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
