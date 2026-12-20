package app.inkstone.ui.ink

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Inkstone's line icons: a 24 grid, 1.6 strokes with round ends, drawn for this app. Tint them with the colour of the words
 * beside them (an Icon or Image with a ColorFilter).
 */
public object InkIcons {
    private fun icon(
        name: String,
        block: PathBuilder.() -> Unit,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            ).build()

    private fun PathBuilder.circle(
        cx: Float,
        cy: Float,
        r: Float,
    ) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx + r, y1 = cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx - r, y1 = cy)
        close()
    }

    /** Two books standing and one leaning on them: the library. */
    public val Library: ImageVector =
        icon("library") {
            moveTo(3.3f, 5.5f)
            lineTo(7.3f, 5.5f)
            lineTo(7.3f, 20f)
            lineTo(3.3f, 20f)
            close()
            moveTo(7.3f, 3.5f)
            lineTo(11.8f, 3.5f)
            lineTo(11.8f, 20f)
            lineTo(7.3f, 20f)
            close()
            moveTo(3.3f, 8.5f)
            lineTo(7.3f, 8.5f)
            moveTo(7.3f, 7f)
            lineTo(11.8f, 7f)
            moveTo(7.3f, 16.5f)
            lineTo(11.8f, 16.5f)
            moveTo(13.4f, 6.6f)
            lineTo(17.3f, 5.6f)
            lineTo(20.9f, 19.6f)
            lineTo(17f, 20.6f)
            close()
        }

    /** The ink drop: discover. */
    public val Discover: ImageVector =
        icon("discover") {
            moveTo(12f, 3.5f)
            curveTo(8f, 9f, 6.5f, 12f, 6.5f, 14.5f)
            arcTo(5.5f, 5.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 17.5f, y1 = 14.5f)
            curveTo(17.5f, 12f, 16f, 9f, 12f, 3.5f)
            close()
        }

    /** A stamped square with a seal circle: extensions. */
    public val Extensions: ImageVector =
        icon("extensions") {
            moveTo(4f, 7f)
            lineTo(4f, 20f)
            lineTo(17f, 20f)
            moveTo(8f, 4f)
            lineTo(20f, 4f)
            lineTo(20f, 16f)
            lineTo(8f, 16f)
            close()
            circle(14f, 10f, 2.4f)
        }

    public val Search: ImageVector =
        icon("search") {
            circle(10.5f, 10.5f, 6f)
            moveTo(15f, 15f)
            lineTo(20f, 20f)
        }

    /** A clock: history. */
    public val History: ImageVector =
        icon("history") {
            circle(12f, 12f, 8.5f)
            moveTo(12f, 7.5f)
            lineTo(12f, 12f)
            lineTo(15f, 14f)
        }

    /** Three sliders: settings. */
    public val Settings: ImageVector =
        icon("settings") {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(4f, 12f)
            lineTo(20f, 12f)
            moveTo(4f, 17f)
            lineTo(20f, 17f)
            circle(9f, 7f, 1.8f)
            circle(15f, 12f, 1.8f)
            circle(7f, 17f, 1.8f)
        }

    /** A bell: new chapters. */
    public val Updates: ImageVector =
        icon("updates") {
            moveTo(6f, 16.5f)
            lineTo(6f, 11f)
            curveTo(6f, 7.7f, 8.7f, 5f, 12f, 5f)
            curveTo(15.3f, 5f, 18f, 7.7f, 18f, 11f)
            lineTo(18f, 16.5f)
            lineTo(19.5f, 18f)
            lineTo(4.5f, 18f)
            close()
            moveTo(10f, 20.5f)
            curveTo(10.6f, 21.3f, 13.4f, 21.3f, 14f, 20.5f)
        }

    /** A calendar page: what comes next. */
    public val Upcoming: ImageVector =
        icon("upcoming") {
            moveTo(4.5f, 6.5f)
            lineTo(19.5f, 6.5f)
            lineTo(19.5f, 19.5f)
            lineTo(4.5f, 19.5f)
            close()
            moveTo(4.5f, 10.5f)
            lineTo(19.5f, 10.5f)
            moveTo(8.5f, 4f)
            lineTo(8.5f, 8f)
            moveTo(15.5f, 4f)
            lineTo(15.5f, 8f)
            moveTo(8.5f, 14.5f)
            lineTo(8.6f, 14.5f)
            moveTo(12f, 14.5f)
            lineTo(12.1f, 14.5f)
        }

    public val Back: ImageVector =
        icon("back") {
            moveTo(15f, 5f)
            lineTo(8f, 12f)
            lineTo(15f, 19f)
        }

    public val Forward: ImageVector =
        icon("forward") {
            moveTo(9f, 5f)
            lineTo(16f, 12f)
            lineTo(9f, 19f)
        }

    public val Plus: ImageVector =
        icon("plus") {
            moveTo(12f, 5f)
            lineTo(12f, 19f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
        }

    public val Check: ImageVector =
        icon("check") {
            moveTo(5f, 12.5f)
            lineTo(10f, 17.5f)
            lineTo(19f, 7f)
        }

    public val Close: ImageVector =
        icon("close") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }

    /** An open book: read. */
    public val Read: ImageVector =
        icon("read") {
            moveTo(12f, 6.5f)
            curveTo(9.5f, 5f, 6.5f, 4.5f, 3.5f, 5f)
            lineTo(3.5f, 18.5f)
            curveTo(6.5f, 18f, 9.5f, 18.5f, 12f, 20f)
            curveTo(14.5f, 18.5f, 17.5f, 18f, 20.5f, 18.5f)
            lineTo(20.5f, 5f)
            curveTo(17.5f, 4.5f, 14.5f, 5f, 12f, 6.5f)
            close()
            moveTo(12f, 6.5f)
            lineTo(12f, 20f)
        }

    public val Download: ImageVector =
        icon("download") {
            moveTo(12f, 4f)
            lineTo(12f, 15f)
            moveTo(7.5f, 10.5f)
            lineTo(12f, 15f)
            lineTo(16.5f, 10.5f)
            moveTo(5f, 20f)
            lineTo(19f, 20f)
        }

    public val Refresh: ImageVector =
        icon("refresh") {
            moveTo(19.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 17f, y1 = 6.4f)
            moveTo(17.5f, 3f)
            lineTo(17.5f, 7f)
            lineTo(13.5f, 7f)
        }

    public val More: ImageVector =
        icon("more") {
            circle(6f, 12f, 0.9f)
            circle(12f, 12f, 0.9f)
            circle(18f, 12f, 0.9f)
        }

    public val Globe: ImageVector =
        icon("globe") {
            circle(12f, 12f, 8.5f)
            moveTo(3.5f, 12f)
            lineTo(20.5f, 12f)
            moveTo(12f, 3.5f)
            curveTo(9.5f, 6.5f, 9.5f, 17.5f, 12f, 20.5f)
            moveTo(12f, 3.5f)
            curveTo(14.5f, 6.5f, 14.5f, 17.5f, 12f, 20.5f)
        }

    public val Filter: ImageVector =
        icon("filter") {
            moveTo(4f, 6f)
            lineTo(20f, 6f)
            moveTo(7f, 12f)
            lineTo(17f, 12f)
            moveTo(10f, 18f)
            lineTo(14f, 18f)
        }

    /** A list with a marker: the chapters. */
    public val Chapters: ImageVector =
        icon("chapters") {
            moveTo(4f, 6f)
            lineTo(5f, 6f)
            moveTo(8f, 6f)
            lineTo(20f, 6f)
            moveTo(4f, 12f)
            lineTo(5f, 12f)
            moveTo(8f, 12f)
            lineTo(20f, 12f)
            moveTo(4f, 18f)
            lineTo(5f, 18f)
            moveTo(8f, 18f)
            lineTo(16f, 18f)
        }

    /** A long strip of frames: the reading mode. */
    public val Strip: ImageVector =
        icon("strip") {
            moveTo(7f, 3f)
            lineTo(17f, 3f)
            lineTo(17f, 21f)
            lineTo(7f, 21f)
            close()
            moveTo(7f, 9f)
            lineTo(17f, 9f)
            moveTo(7f, 15f)
            lineTo(17f, 15f)
        }

    /** Two facing pages: paged reading. */
    public val Pages: ImageVector =
        icon("pages") {
            moveTo(3f, 5f)
            lineTo(11f, 6.5f)
            lineTo(11f, 20f)
            lineTo(3f, 18.5f)
            close()
            moveTo(21f, 5f)
            lineTo(13f, 6.5f)
            lineTo(13f, 20f)
            lineTo(21f, 18.5f)
            close()
        }

    /** Arrows both ways: the reading direction. */
    public val Direction: ImageVector =
        icon("direction") {
            moveTo(4f, 9f)
            lineTo(20f, 9f)
            moveTo(16f, 5f)
            lineTo(20f, 9f)
            lineTo(16f, 13f)
            moveTo(20f, 15f)
            lineTo(4f, 15f)
            moveTo(8f, 11f)
            lineTo(4f, 15f)
            lineTo(8f, 19f)
        }

    /** A play triangle. */
    public val Play: ImageVector =
        icon("play") {
            moveTo(8f, 5f)
            lineTo(19f, 12f)
            lineTo(8f, 19f)
            close()
        }

    /** Two bars. */
    public val Pause: ImageVector =
        icon("pause") {
            moveTo(8f, 5f)
            lineTo(8f, 19f)
            moveTo(16f, 5f)
            lineTo(16f, 19f)
        }

    /** A glyph and its translation. */
    public val Translate: ImageVector =
        icon("translate") {
            moveTo(3f, 6f)
            lineTo(12f, 6f)
            moveTo(7.5f, 4f)
            lineTo(7.5f, 6f)
            moveTo(10f, 6f)
            curveTo(9f, 10f, 7f, 13f, 4f, 15f)
            moveTo(6f, 9.5f)
            curveTo(7f, 11.5f, 8.5f, 13f, 10.5f, 14f)
            moveTo(12.5f, 20f)
            lineTo(16.5f, 10f)
            lineTo(20.5f, 20f)
            moveTo(14f, 17f)
            lineTo(19f, 17f)
        }

    /** A small and a large A. */
    public val TypeSize: ImageVector =
        icon("type") {
            moveTo(3f, 19f)
            lineTo(7f, 9f)
            lineTo(11f, 19f)
            moveTo(4.5f, 15.5f)
            lineTo(9.5f, 15.5f)
            moveTo(12f, 19f)
            lineTo(16.5f, 5f)
            lineTo(21f, 19f)
            moveTo(13.8f, 14f)
            lineTo(19.2f, 14f)
        }

    /** A speaker with a wave: read aloud. */
    public val Listen: ImageVector =
        icon("listen") {
            moveTo(4f, 9.5f)
            lineTo(7.5f, 9.5f)
            lineTo(12f, 5.5f)
            lineTo(12f, 18.5f)
            lineTo(7.5f, 14.5f)
            lineTo(4f, 14.5f)
            close()
            moveTo(15.5f, 9f)
            curveTo(17f, 10.5f, 17f, 13.5f, 15.5f, 15f)
            moveTo(18f, 6.5f)
            curveTo(21f, 9.5f, 21f, 14.5f, 18f, 17.5f)
        }

    /** A ribbon: a bookmark. */
    public val Bookmark: ImageVector =
        icon("bookmark") {
            moveTo(6.5f, 3.5f)
            lineTo(17.5f, 3.5f)
            lineTo(17.5f, 20.5f)
            lineTo(12f, 16f)
            lineTo(6.5f, 20.5f)
            close()
        }

    /** An arrow turning back: ten seconds back. */
    public val Rewind: ImageVector =
        icon("rewind") {
            moveTo(5f, 12f)
            arcTo(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 12f, y1 = 19f)
            moveTo(5f, 12f)
            arcTo(7f, 7f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 17f, y1 = 7f)
            moveTo(5f, 7f)
            lineTo(5f, 12f)
            lineTo(10f, 12f)
        }

    /** An arrow turning on: ten seconds on. */
    public val Ahead: ImageVector =
        icon("ahead") {
            moveTo(19f, 12f)
            arcTo(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = false, x1 = 12f, y1 = 19f)
            moveTo(19f, 12f)
            arcTo(7f, 7f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 7f, y1 = 7f)
            moveTo(19f, 7f)
            lineTo(19f, 12f)
            lineTo(14f, 12f)
        }

    /** A frame with two lines of words: subtitles. */
    public val Subtitles: ImageVector =
        icon("subtitles") {
            moveTo(4f, 5.5f)
            lineTo(20f, 5.5f)
            lineTo(20f, 18.5f)
            lineTo(4f, 18.5f)
            close()
            moveTo(7f, 12.5f)
            lineTo(11f, 12.5f)
            moveTo(13f, 12.5f)
            lineTo(17f, 12.5f)
            moveTo(7f, 15.5f)
            lineTo(14f, 15.5f)
        }

    /** Three stacked plates: servers and qualities. */
    public val Servers: ImageVector =
        icon("servers") {
            moveTo(12f, 4f)
            lineTo(20f, 8f)
            lineTo(12f, 12f)
            lineTo(4f, 8f)
            close()
            moveTo(4f, 12f)
            lineTo(12f, 16f)
            lineTo(20f, 12f)
            moveTo(4f, 16f)
            lineTo(12f, 20f)
            lineTo(20f, 16f)
        }

    /** A chevron to the left, for steps. */
    public val StepBack: ImageVector =
        icon("step-back") {
            moveTo(17f, 5f)
            lineTo(10f, 12f)
            lineTo(17f, 19f)
            moveTo(7f, 5f)
            lineTo(7f, 19f)
        }

    /** A chevron to the right, for steps. */
    public val StepForward: ImageVector =
        icon("step-forward") {
            moveTo(7f, 5f)
            lineTo(14f, 12f)
            lineTo(7f, 19f)
            moveTo(17f, 5f)
            lineTo(17f, 19f)
        }

    /** Eye: show what is hidden. */
    public val Eye: ImageVector =
        icon("eye") {
            moveTo(2.5f, 12f)
            curveTo(5f, 7f, 8.5f, 5f, 12f, 5f)
            curveTo(15.5f, 5f, 19f, 7f, 21.5f, 12f)
            curveTo(19f, 17f, 15.5f, 19f, 12f, 19f)
            curveTo(8.5f, 19f, 5f, 17f, 2.5f, 12f)
            close()
            circle(12f, 12f, 3f)
        }

    /** A grid of four. */
    public val Grid: ImageVector =
        icon("grid") {
            moveTo(4f, 4f)
            lineTo(10f, 4f)
            lineTo(10f, 10f)
            lineTo(4f, 10f)
            close()
            moveTo(14f, 4f)
            lineTo(20f, 4f)
            lineTo(20f, 10f)
            lineTo(14f, 10f)
            close()
            moveTo(4f, 14f)
            lineTo(10f, 14f)
            lineTo(10f, 20f)
            lineTo(4f, 20f)
            close()
            moveTo(14f, 14f)
            lineTo(20f, 14f)
            lineTo(20f, 20f)
            lineTo(14f, 20f)
            close()
        }

    /** Four corners pulled out: full screen. */
    public val Expand: ImageVector =
        icon("expand") {
            moveTo(4f, 9f)
            lineTo(4f, 4f)
            lineTo(9f, 4f)
            moveTo(15f, 4f)
            lineTo(20f, 4f)
            lineTo(20f, 9f)
            moveTo(20f, 15f)
            lineTo(20f, 20f)
            lineTo(15f, 20f)
            moveTo(9f, 20f)
            lineTo(4f, 20f)
            lineTo(4f, 15f)
        }

    /** Four corners pushed in: back to a window. */
    public val Shrink: ImageVector =
        icon("shrink") {
            moveTo(9f, 4f)
            lineTo(9f, 9f)
            lineTo(4f, 9f)
            moveTo(20f, 9f)
            lineTo(15f, 9f)
            lineTo(15f, 4f)
            moveTo(15f, 20f)
            lineTo(15f, 15f)
            lineTo(20f, 15f)
            moveTo(4f, 15f)
            lineTo(9f, 15f)
            lineTo(9f, 20f)
        }

    /** A speech bubble: comments. */
    public val Comments: ImageVector =
        icon("comments") {
            moveTo(5f, 5f)
            lineTo(19f, 5f)
            lineTo(19f, 16f)
            lineTo(11f, 16f)
            lineTo(7f, 19.5f)
            lineTo(7f, 16f)
            lineTo(5f, 16f)
            close()
            moveTo(8.5f, 9.5f)
            lineTo(15.5f, 9.5f)
            moveTo(8.5f, 12.5f)
            lineTo(13f, 12.5f)
        }

    /** Angle brackets: source code. */
    public val Code: ImageVector =
        icon("code") {
            moveTo(8.5f, 7f)
            lineTo(3.5f, 12f)
            lineTo(8.5f, 17f)
            moveTo(15.5f, 7f)
            lineTo(20.5f, 12f)
            lineTo(15.5f, 17f)
        }

    /** A speaker with two waves: sound on. */
    public val Volume: ImageVector =
        icon("volume") {
            moveTo(4f, 9.5f)
            lineTo(7.5f, 9.5f)
            lineTo(12f, 5.5f)
            lineTo(12f, 18.5f)
            lineTo(7.5f, 14.5f)
            lineTo(4f, 14.5f)
            close()
            moveTo(15.5f, 9f)
            curveTo(17f, 10.5f, 17f, 13.5f, 15.5f, 15f)
            moveTo(18f, 6.5f)
            curveTo(21f, 9.5f, 21f, 14.5f, 18f, 17.5f)
        }

    /** A speaker crossed out: muted. */
    public val Muted: ImageVector =
        icon("muted") {
            moveTo(4f, 9.5f)
            lineTo(7.5f, 9.5f)
            lineTo(12f, 5.5f)
            lineTo(12f, 18.5f)
            lineTo(7.5f, 14.5f)
            lineTo(4f, 14.5f)
            close()
            moveTo(16f, 9.5f)
            lineTo(21f, 14.5f)
            moveTo(21f, 9.5f)
            lineTo(16f, 14.5f)
        }

    /** A screen with a triangle under it: AirPlay. */
    public val AirPlay: ImageVector =
        icon("airplay") {
            moveTo(7f, 17f)
            lineTo(4f, 17f)
            lineTo(4f, 5f)
            lineTo(20f, 5f)
            lineTo(20f, 17f)
            lineTo(17f, 17f)
            moveTo(12f, 14f)
            lineTo(16.5f, 19.5f)
            lineTo(7.5f, 19.5f)
            close()
        }

    /** A screen open at its lower corner, with waves rising from it: play on a TV. */
    public val Cast: ImageVector =
        icon("cast") {
            moveTo(4f, 9f)
            lineTo(4f, 5f)
            lineTo(20f, 5f)
            lineTo(20f, 19f)
            lineTo(14f, 19f)
            moveTo(4f, 17.5f)
            arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 5.5f, y1 = 19f)
            moveTo(4f, 14.5f)
            arcTo(4.5f, 4.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 8.5f, y1 = 19f)
            moveTo(4f, 11.5f)
            arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 11.5f, y1 = 19f)
        }
}
