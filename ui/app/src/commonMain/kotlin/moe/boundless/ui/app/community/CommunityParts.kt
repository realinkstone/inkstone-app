package moe.boundless.ui.app.community

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.community.FrameSpec
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.LookRules
import moe.boundless.core.model.community.Medal
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.TagStyle
import moe.boundless.data.social.CommunityError
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cx_err_banned
import moe.boundless.ui.app.resources.cx_err_bars
import moe.boundless.ui.app.resources.cx_err_cooldown
import moe.boundless.ui.app.resources.cx_err_filtered
import moe.boundless.ui.app.resources.cx_err_forbidden
import moe.boundless.ui.app.resources.cx_err_full
import moe.boundless.ui.app.resources.cx_err_invalid
import moe.boundless.ui.app.resources.cx_err_leader
import moe.boundless.ui.app.resources.cx_err_limit
import moe.boundless.ui.app.resources.cx_err_not_accepting
import moe.boundless.ui.app.resources.cx_err_not_found
import moe.boundless.ui.app.resources.cx_err_nudge_today
import moe.boundless.ui.app.resources.cx_err_offline
import moe.boundless.ui.app.resources.cx_err_other
import moe.boundless.ui.app.resources.cx_err_pending
import moe.boundless.ui.app.resources.cx_err_rank_limit
import moe.boundless.ui.app.resources.cx_err_restricted
import moe.boundless.ui.app.resources.cx_err_unauthorized
import moe.boundless.ui.app.resources.cx_failed_title
import moe.boundless.ui.app.resources.cx_mode_closed
import moe.boundless.ui.app.resources.cx_mode_invite
import moe.boundless.ui.app.resources.cx_mode_open
import moe.boundless.ui.app.resources.cx_mode_request
import moe.boundless.ui.app.resources.cx_retry
import moe.boundless.ui.app.resources.cx_season_chip
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * What the platform words for the Community pages: a short "2 h ago", the long month of a season, and the clipboard and share
 * sheet. Every host passes its own; [now] is the wall clock in millis.
 */
public class CommunityOptions(
    public val ago: (epochMillis: Long) -> String,
    public val monthName: (season: String?) -> String? = { it },
    public val onCopy: (String) -> Unit = {},
    public val onShareText: (String) -> Unit = {},
    public val language: String = "en",
    public val onOpenUrl: (String) -> Unit = {},
)

/** The status and metal tokens of the Community design. */
internal object CommunityPalette {
    val Ok = Color(0xFF4DDBAB)
    val Warn = Color(0xFFF2B34D)
    val Bad = Color(0xFFFF6B6B)
    val Roleplay = Color(0xFF8A3FE8)

    val Gold = listOf(Color(0xFFE8732A), Color(0xFFFFC66D), Color(0xFFF2954A))
    val Silver = listOf(Color(0xFFC7C7CF), Color(0xFFE8E8ED), Color(0xFFA3A3AD))
    val Bronze = listOf(Color(0xFF8A4B22), Color(0xFFE9B07D), Color(0xFFC97B45))

    private val GoldLight = Color(0xFFFFC66D)
    private val SilverLight = Color(0xFFC7C7CF)
    private val BronzeLight = Color(0xFFC97B45)

    /** The three stops of a metal, or null for a frame that is not one. */
    fun metal(frame: LookFrame): List<Color>? =
        when (frame) {
            LookFrame.Gold -> Gold
            LookFrame.Silver -> Silver
            LookFrame.Bronze -> Bronze
            else -> null
        }

    fun metal(medal: Medal): List<Color> =
        when (medal) {
            Medal.Gold -> Gold
            Medal.Silver -> Silver
            Medal.Bronze -> Bronze
        }

    /** The light end of a metal, which a numeral or a chip is drawn in. */
    fun metalLight(medal: Medal): Color =
        when (medal) {
            Medal.Gold -> GoldLight
            Medal.Silver -> SilverLight
            Medal.Bronze -> BronzeLight
        }

    /** A `#RRGGBB` word as a colour, or [fallback] when it does not parse. */
    fun hex(
        word: String?,
        fallback: Color = Color.Unspecified,
    ): Color {
        if (word == null || word.length != 7 || word[0] != '#') return fallback
        val value = word.substring(1).toLongOrNull(16) ?: return fallback
        return Color(0xFF000000L or value)
    }
}

/** The medal of a season place: gold, silver, bronze for the first three, and null from fourth on. */
internal fun medalOfPlace(position: Int): Medal? =
    when (position) {
        1 -> Medal.Gold
        2 -> Medal.Silver
        3 -> Medal.Bronze
        else -> null
    }

private const val INNER_GAP_DP = 3f
private const val INNER_ALPHA = 0.55f
private const val WASH_ALPHA = 0.14f
private const val SHEEN_HALF_WIDTH = 0.08f

/** What the card ring draws, worked out from the shared [FrameSpec]. Only Sheen moves, and it stands still with reduced motion. */
internal data class FramePaint(
    val colors: List<Color>,
    val outerDp: Float,
    val innerDp: Float,
    val loops: Boolean,
    val periodMillis: Int,
    val wash: Boolean,
) {
    val visible: Boolean get() = colors.isNotEmpty() && outerDp > 0f

    companion object {
        private val Hidden = FramePaint(emptyList(), 0f, 0f, loops = false, periodMillis = 0, wash = false)

        fun of(
            spec: FrameSpec?,
            reduceMotion: Boolean,
        ): FramePaint {
            if (spec == null || !spec.visible) return Hidden
            val colors = CommunityPalette.metal(spec.frame) ?: spec.ring.map { CommunityPalette.hex(it, Color.Gray) }
            return FramePaint(
                colors = colors,
                outerDp = spec.outerWidthDp,
                innerDp = spec.innerWidthDp,
                loops = spec.frame == LookFrame.Sheen && !reduceMotion,
                periodMillis = spec.sweepMillis.toInt(),
                wash = spec.frame == LookFrame.Aurora,
            )
        }
    }
}

/**
 * A card that wears a frame: the content, then the ring of [look]'s frame drawn over its edge, from the shared [FrameSpec]. A null
 * look or the Plain frame draws nothing. Sheen is the one frame that moves; [animated] false (a picker tile, Reduce Motion) holds it.
 */
@Composable
internal fun ProfileCardFrame(
    look: Look?,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(4.dp),
    animated: Boolean = true,
    content: @Composable () -> Unit,
) {
    val paint = remember(look, animated) { FramePaint.of(look?.let { FrameSpec.of(it) }, !animated) }
    val angle =
        if (paint.loops) {
            rememberInfiniteTransition(label = "sheen")
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(tween(paint.periodMillis, easing = LinearEasing), RepeatMode.Restart),
                    label = "sheenAngle",
                )
        } else {
            null
        }
    Box(
        modifier =
            modifier.drawWithContent {
                drawContent()
                if (paint.visible) drawFrame(paint, shape, angle?.value ?: 0f)
            },
    ) {
        content()
    }
}

private fun DrawScope.drawFrame(
    paint: FramePaint,
    shape: RoundedCornerShape,
    angle: Float,
) {
    val outer = paint.outerDp.dp.toPx()
    val base = ringBrush(paint.colors, size)
    if (paint.wash) {
        val outline = shape.createOutline(size, layoutDirection, this)
        val reach = size.maxDimension
        drawWash(outline, paint.colors.first(), Offset.Zero, reach)
        drawWash(outline, paint.colors[1.coerceAtMost(paint.colors.lastIndex)], Offset(size.width, size.height), reach)
    }
    ring(shape, outer / 2f, outer, base)
    if (paint.innerDp > 0f) {
        val inset = outer + INNER_GAP_DP.dp.toPx()
        ring(
            shape,
            inset + paint.innerDp.dp.toPx() / 2f,
            paint.innerDp.dp.toPx(),
            SolidColor(paint.colors.first().copy(alpha = INNER_ALPHA)),
        )
    }
    if (paint.loops) ring(shape, outer / 2f, outer, sheenBrush(angle / 360f, size))
}

private fun DrawScope.drawWash(
    outline: Outline,
    color: Color,
    center: Offset,
    reach: Float,
) {
    drawOutline(outline, Brush.radialGradient(listOf(color.copy(alpha = WASH_ALPHA), Color.Transparent), center, reach * 0.9f))
}

// One stroke of the ring, inset so its outer edge sits on the card's edge.
private fun DrawScope.ring(
    shape: RoundedCornerShape,
    inset: Float,
    width: Float,
    brush: Brush,
) {
    val inner = Size(size.width - inset * 2f, size.height - inset * 2f)
    if (inner.width <= 0f || inner.height <= 0f) return
    val outline = shape.createOutline(inner, layoutDirection, this)
    translate(inset, inset) { drawOutline(outline, brush, style = Stroke(width)) }
}

private fun ringBrush(
    colors: List<Color>,
    size: Size,
): Brush =
    if (colors.size == 1) {
        SolidColor(colors.first())
    } else {
        Brush.linearGradient(colors, start = Offset.Zero, end = Offset(size.width, size.height))
    }

// A bright arc centred on [at] (0 to 1 round the ring), as the stops of a sweep that wraps.
private fun sheenBrush(
    at: Float,
    size: Size,
): Brush {
    fun alphaAt(x: Float): Float {
        val d = abs(x - at).let { min(it, 1f - it) }
        return (1f - d / SHEEN_HALF_WIDTH).coerceAtLeast(0f) * 0.85f
    }
    val points = listOf(0f, at - SHEEN_HALF_WIDTH, at, at + SHEEN_HALF_WIDTH, 1f).filter { it in 0f..1f }.distinct().sorted()
    val stops = points.map { it to Color.White.copy(alpha = alphaAt(it)) }.toTypedArray()
    return Brush.sweepGradient(*stops, center = Offset(size.width / 2f, size.height / 2f))
}

private const val GRADIENT_DEGREES = 120.0
private const val LINES_DEGREES = 135.0
private const val LINES_STEP_DP = 14f
private const val LINES_WIDTH_DP = 2f
private const val LINES_ALPHA = 0.07f
private const val DOTS_STEP_DP = 16f
private const val DOTS_RADIUS_DP = 1.4f
private const val DOTS_ALPHA = 0.16f
private const val WAVES_STEP_DP = 18f
private const val WAVES_WIDTH_DP = 2f
private const val WAVES_ALPHA = 0.08f
private const val TAG_DROP_DP = 14

/** The banner band of a guild card: a pattern over two colours, never a picture, and the tag pill on its lower edge. */
@Composable
internal fun GuildBanner(
    look: Look,
    tag: String,
    modifier: Modifier = Modifier,
    height: Dp = 74.dp,
    shape: Shape = RoundedCornerShape(0.dp),
    showTag: Boolean = true,
) {
    Box(modifier = modifier.fillMaxWidth().height(height)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .drawBehind { drawBanner(look) },
        )
        if (showTag) {
            GuildTagPill(tag, look, Modifier.align(Alignment.BottomStart).padding(start = 16.dp).offset(y = TAG_DROP_DP.dp))
        }
    }
}

/** The tag of a guild on its pill. Plain sits on the ground, Outline is a line in the pill colour, Solid a fill of it. */
@Composable
internal fun GuildTagPill(
    tag: String,
    look: Look,
    modifier: Modifier = Modifier,
) {
    val pill = remember(look.c0, look.c1) { CommunityPalette.hex(LookRules.contrast(look).pillHex, Color.White) }
    val shape = RoundedCornerShape(50)
    val (fill, line, ink) =
        when (look.tagStyle) {
            TagStyle.Plain -> Triple(MintColors.Page, MintColors.Line, MintColors.Bone)
            TagStyle.Outline -> Triple(MintColors.Surface, pill, MintColors.Bone)
            TagStyle.Solid -> Triple(pill, pill, if (pill.luminance() > 0.5f) MintColors.Ink else Color.White)
        }
    BasicText(
        tag,
        modifier =
            modifier
                .clip(shape)
                .background(fill)
                .border(1.dp, line, shape)
                .padding(horizontal = 11.dp, vertical = 5.dp),
        style = MintType.label(LocalMintFonts.current).copy(color = ink, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun DrawScope.drawBanner(look: Look) {
    val c0 = CommunityPalette.hex(look.c0, Color(0xFF4B3AED))
    val c1 = CommunityPalette.hex(look.c1, Color(0xFF17AACB))
    // The CSS angle runs clockwise from up; the gradient line is as long as the box projected on it.
    val rad = GRADIENT_DEGREES * PI / 180.0
    val dx = sin(rad).toFloat()
    val dy = (-cos(rad)).toFloat()
    val length = abs(size.width * dx) + abs(size.height * dy)
    val mid = Offset(size.width / 2f, size.height / 2f)
    val half = Offset(dx * length / 2f, dy * length / 2f)
    drawRect(Brush.linearGradient(listOf(c0, c1), start = mid - half, end = mid + half))
    clipRect {
        when (look.pattern) {
            LookPattern.Lines -> drawLines()
            LookPattern.Dots -> drawDots()
            LookPattern.Waves -> drawWaves()
        }
    }
}

private fun DrawScope.drawLines() {
    val rad = LINES_DEGREES * PI / 180.0
    val dir = Offset(sin(rad).toFloat(), (-cos(rad)).toFloat())
    val across = Offset(-dir.y, dir.x)
    val step = LINES_STEP_DP.dp.toPx()
    val reach = hypot(size.width, size.height)
    val mid = Offset(size.width / 2f, size.height / 2f)
    val count = (reach / step).toInt() + 1
    for (k in -count..count) {
        val at = mid + dir * (k * step)
        drawLine(Color.White.copy(alpha = LINES_ALPHA), at - across * reach, at + across * reach, strokeWidth = LINES_WIDTH_DP.dp.toPx())
    }
}

private fun DrawScope.drawDots() {
    val step = DOTS_STEP_DP.dp.toPx()
    val color = Color.White.copy(alpha = DOTS_ALPHA)
    var y = step / 2f
    while (y < size.height + step) {
        var x = step / 2f
        while (x < size.width + step) {
            drawCircle(color, DOTS_RADIUS_DP.dp.toPx(), Offset(x, y))
            x += step
        }
        y += step
    }
}

private fun DrawScope.drawWaves() {
    val step = WAVES_STEP_DP.dp.toPx()
    val center = Offset(size.width, size.height * 1.4f)
    val farthest = hypot(center.x, center.y)
    val color = Color.White.copy(alpha = WAVES_ALPHA)
    var r = step
    while (r < farthest) {
        drawCircle(color, r, center, style = Stroke(WAVES_WIDTH_DP.dp.toPx()))
        r += step
    }
}

/** The banner as a small swatch, for the pattern picker and a list row. */
@Composable
internal fun BannerSwatch(
    look: Look,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).drawBehind { drawBanner(look) })
}

private const val FILL_MILLIS = 900
private const val STROKE_PX = 3f

/**
 * A big board numeral of the top three, in the metal of its place. The first is filled; the second and third are outlined. [filled]
 * draws any of them filled, and [animate] lets the fill come in once, never looping.
 */
@Composable
internal fun BoardNumeral(
    position: Int,
    modifier: Modifier = Modifier,
    size: TextUnit = 54.sp,
    filled: Boolean = position == 1,
    animate: Boolean = false,
) {
    val medal = medalOfPlace(position)
    val fill = remember { Animatable(if (filled && !animate) 1f else 0f) }
    LaunchedEffect(filled, animate) {
        val target = if (filled) 1f else 0f
        if (animate) fill.animateTo(target, tween(FILL_MILLIS)) else fill.snapTo(target)
    }
    val fonts = LocalMintFonts.current
    val base: TextStyle =
        remember(fonts, size) {
            MintType
                .display(
                    fonts,
                ).copy(fontSize = size, lineHeight = size * 0.95f, fontWeight = FontWeight.Bold, letterSpacing = (-0.05).em)
        }
    if (medal == null) {
        BasicText(position.toString(), modifier, style = base.copy(color = MintColors.Dim, textAlign = TextAlign.Center))
        return
    }
    val stops = CommunityPalette.metal(medal)
    Box(modifier) {
        BasicText(
            position.toString(),
            style = base.copy(color = CommunityPalette.metalLight(medal), drawStyle = Stroke(STROKE_PX)),
            maxLines = 1,
        )
        BasicText(
            position.toString(),
            Modifier.graphicsLayer { alpha = fill.value },
            style = base.copy(brush = Brush.linearGradient(stops)),
            maxLines = 1,
        )
    }
}

/** A reader's picture, or their first letter on a gradient of their accent. */
@Composable
internal fun AvatarMark(
    name: String,
    portrait: String?,
    accent: String?,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) {
    val cover = LocalCover.current
    val tint = remember(accent) { CommunityPalette.hex(accent, MintColors.Gold) }
    val brush = remember(tint) { Brush.linearGradient(listOf(tint, lerp(tint, Color.Black, 0.4f))) }
    val ink = remember(tint) { if (lerp(tint, Color.Black, 0.2f).luminance() > 0.4f) Color(0xFF14161F) else Color.White }
    Box(modifier.size(size).clip(CircleShape).background(brush), contentAlignment = Alignment.Center) {
        if (portrait.isNullOrBlank()) {
            BasicText(name.take(1).uppercase(), style = MintType.title(LocalMintFonts.current).copy(color = ink), maxLines = 1)
        } else {
            cover(ImageRef(portrait), false, Modifier.fillMaxSize())
        }
    }
}

/** A reader's picture, or their first letter on a gradient of their accent. */
@Composable
internal fun PersonAvatar(
    person: Person,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) = AvatarMark(person.displayName.ifBlank { person.username }, person.portrait, person.accent, modifier, size)

/** A short word in a bordered pill, in [tone]. Every colour state of the design also has a word. */
@Composable
internal fun TonePill(
    text: String,
    tone: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    val shape = RoundedCornerShape(50)
    BasicText(
        text,
        modifier =
            modifier
                .clip(shape)
                .then(if (filled) Modifier.background(tone.copy(alpha = 0.18f)) else Modifier.border(1.dp, tone.copy(alpha = 0.45f), shape))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        style = MintType.label(LocalMintFonts.current).copy(color = tone, fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Open, Request, Invite only or Closed, in the colour and the word of the mode. */
@Composable
internal fun ModePill(
    mode: JoinMode,
    modifier: Modifier = Modifier,
) {
    val (word, tone) =
        when (mode) {
            JoinMode.Open -> Res.string.cx_mode_open to CommunityPalette.Ok
            JoinMode.Request -> Res.string.cx_mode_request to CommunityPalette.Warn
            JoinMode.Invite -> Res.string.cx_mode_invite to MintColors.Dim
            JoinMode.Closed -> Res.string.cx_mode_closed to MintColors.Dim
        }
    TonePill(stringResource(word), tone, modifier)
}

/** The Season chip: the place a guild finished, in the metal of its place. */
@Composable
internal fun SeasonChip(
    medal: Medal,
    modifier: Modifier = Modifier,
    place: Int? = null,
) {
    TonePill(
        stringResource(Res.string.cx_season_chip, place ?: (medal.ordinal + 1)),
        CommunityPalette.metalLight(medal),
        modifier,
        filled = true,
    )
}

/** The words for a refusal, chosen by the server's error code. The server's own English text is never shown. */
@Composable
internal fun communityErrorText(error: CommunityError): String =
    stringResource(
        when (error) {
            is CommunityError.Unauthorized -> Res.string.cx_err_unauthorized
            is CommunityError.Forbidden -> Res.string.cx_err_forbidden
            is CommunityError.NotFound -> Res.string.cx_err_not_found
            is CommunityError.Cooldown -> Res.string.cx_err_cooldown
            is CommunityError.Banned -> Res.string.cx_err_banned
            is CommunityError.BarsNotMet -> Res.string.cx_err_bars
            is CommunityError.Full -> Res.string.cx_err_full
            is CommunityError.Pending -> Res.string.cx_err_pending
            is CommunityError.Leader -> Res.string.cx_err_leader
            is CommunityError.Limit -> Res.string.cx_err_limit
            is CommunityError.Filtered -> Res.string.cx_err_filtered
            is CommunityError.Invalid -> Res.string.cx_err_invalid
            is CommunityError.RankLimit -> Res.string.cx_err_rank_limit
            is CommunityError.NotAccepting -> Res.string.cx_err_not_accepting
            is CommunityError.NudgeToday -> Res.string.cx_err_nudge_today
            is CommunityError.Restricted -> Res.string.cx_err_restricted
            is CommunityError.Failed -> Res.string.cx_err_offline
            is CommunityError.Other -> Res.string.cx_err_other
        },
    )

/** A failure with its words and a way to try again. */
@Composable
internal fun CommunityFailure(
    error: CommunityError?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(Res.string.cx_failed_title),
) {
    Column(modifier.fillMaxWidth()) {
        QuietNote(title, error?.let { communityErrorText(it) })
        MintButton(stringResource(Res.string.cx_retry), onRetry)
    }
}

/** A guild name with its tag after it in the dim ink, for a row that has room for one line. */
internal fun taggedName(
    name: String,
    tag: String,
): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        append(name)
        if (tag.isNotBlank()) {
            append("  ")
            pushStyle(
                androidx.compose.ui.text
                    .SpanStyle(color = MintColors.Dim, fontWeight = FontWeight.Medium),
            )
            append(tag)
            pop()
        }
    }

/** Whole days from [now] to [endsAt], never below 0, or null when there is no end. */
internal fun daysLeft(
    endsAt: Long?,
    now: Long,
): Int? = endsAt?.let { ((it - now).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt() }

/** How much of the season has passed, 0 to 1, or null when its dates are not known. */
internal fun seasonProgress(
    startsAt: Long?,
    endsAt: Long?,
    now: Long,
): Float? {
    if (startsAt == null || endsAt == null || endsAt <= startsAt) return null
    return ((now - startsAt).toFloat() / (endsAt - startsAt).toFloat()).coerceIn(0f, 1f)
}

/** A share of points, 0 to 1, as a percent with one decimal when below ten. */
internal fun shareText(fraction: Double): String {
    val percent = fraction * 100.0
    return if (percent < TEN) {
        val tenths = kotlin.math.round(percent * 10.0).toLong()
        "${tenths / 10}.${tenths % 10}%"
    } else {
        "${kotlin.math.round(percent).toLong()}%"
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
private const val TEN = 10.0

/** The page padding every Community list uses: the gutter and a gap under the last row. */
internal val CommunityBottom = 40.dp
internal val CommunityGutter = MintMetrics.Gutter
