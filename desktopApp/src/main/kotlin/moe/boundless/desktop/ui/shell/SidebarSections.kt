package moe.boundless.desktop.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.desktop.ui.HoverTip
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.account.AccountRules
import moe.boundless.desktop.ui.account.AvatarDisc
import moe.boundless.desktop.ui.focusRing
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel

/** The title the reader stopped at, as the Continue Reading card of the sidebar shows it. [progress] is 0 to 1, null while unknown. */
@Stable
internal data class ResumeCard(
    val key: String,
    val title: String,
    val chapter: String?,
    val cover: ImageRef?,
    val progress: Float?,
    val newChapters: Int = 0,
)

/** What the footer of the sidebar shows of the account. */
internal sealed interface ProfileFooter {
    /** The account is still being read: nothing shows yet. */
    data object Hidden : ProfileFooter

    data object SignedOut : ProfileFooter

    data class SignedIn(
        val name: String,
        val handle: String?,
        val avatarUrl: String?,
    ) : ProfileFooter
}

/** The words and numbers of the sections, so a test pins them. */
internal object SidebarSections {
    /** The badge of the Library item: the count, or 99+ for a large one, empty for none. */
    fun badgeText(count: Int): String =
        when {
            count <= 0 -> ""
            count > MAX_BADGE -> "$MAX_BADGE+"
            else -> count.toString()
        }

    /** The share of the Continue Reading card's bar that is filled, kept between nothing and all of it. */
    fun bar(progress: Float?): Float = (progress ?: 0f).coerceIn(0f, 1f)

    /** The sentence a screen reader hears for the card. */
    fun spoken(card: ResumeCard): String = "Continue reading ${card.title}" + (card.chapter?.let { ", $it" } ?: "")

    /** Whether the Continue Reading card shows: in the open sidebar only, and only while there is a title. */
    fun showsResume(
        card: ResumeCard?,
        labels: Float,
    ): Boolean = card != null && labels > RESUME_LABELS

    private const val MAX_BADGE = 99
    private const val RESUME_LABELS = 0.3f
}

/** A fade and a rise as this arrives, after [delayMillis]. Under Reduce Motion it is there at once. */
@Composable
internal fun Modifier.arrive(delayMillis: Int = 0): Modifier {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) {
            delay(delayMillis.toLong())
            progress.animateTo(1f, tween(ARRIVE_MS, easing = Motion.Standard))
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * ARRIVE_RISE_DP * density
    }
}

private const val ARRIVE_MS = 320
private const val ARRIVE_RISE_DP = 10f

/**
 * The title read last: its cover, the chapter, how far along, and one click to pick it up where it was left. It slides up into the
 * sidebar when there is something to continue and goes the same way when there is not.
 */
@Composable
internal fun ResumeSection(
    card: ResumeCard?,
    labels: Float,
    onResume: () -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val enter =
        if (reduce) {
            EnterTransition.None
        } else {
            fadeIn(tween(SECTION_MS)) +
                expandVertically(tween(SECTION_MS, easing = Motion.Standard))
        }
    val exit =
        if (reduce) {
            ExitTransition.None
        } else {
            fadeOut(tween(SECTION_MS / 2)) +
                shrinkVertically(tween(SECTION_MS, easing = Motion.Standard))
        }
    AnimatedVisibility(SidebarSections.showsResume(card, labels), enter = enter, exit = exit) {
        // The last card is kept while it fades out, so the exit does not draw an empty box.
        val kept = remember { arrayOfNulls<ResumeCard>(1) }
        if (card != null) kept[0] = card
        kept[0]?.let { ResumeCardView(it, onResume) }
    }
}

private const val SECTION_MS = 260

@Composable
private fun ResumeCardView(
    card: ResumeCard,
    onResume: () -> Unit,
) {
    val accent = LocalMintAccent.current
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(12.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val lift by animateFloatAsState(if (hovered) 1f else 0f, tween(Motion.HOVER_MS), label = "resumeLift")
    val press by animateFloatAsState(if (pressed) PRESS else 1f, tween(Motion.HOVER_MS), label = "resumePress")
    val bar by animateFloatAsState(SidebarSections.bar(card.progress), tween(BAR_MS, easing = Motion.Standard), label = "resumeBar")
    HoverTip(SidebarSections.spoken(card)) {
        Row(
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }.clip(shape)
                .background(MintColors.Surface)
                .drawBehind { drawRect(MintColors.Bone.copy(alpha = lift * 0.04f)) }
                .border(MintMetrics.Hairline, if (hovered) accent.copy(alpha = 0.6f) else MintColors.Line, shape)
                .hoverable(source)
                .pointerHoverIcon(PointerIcon.Hand)
                .focusRing(source, shape)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onResume)
                .semantics { contentDescription = SidebarSections.spoken(card) }
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(COVER_W).height(COVER_H).clip(RoundedCornerShape(4.dp))) {
                RemoteImage(card.cover, Modifier.matchParentSize())
                Box(
                    Modifier.matchParentSize().graphicsLayer { alpha = lift }.background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp), tint = MintColors.Bone)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MonoLabel("Continue", color = accent)
                BasicText(
                    card.title,
                    style = MintType.title(fonts).copy(fontSize = 14.sp, lineHeight = 18.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                card.chapter?.let {
                    BasicText(it, style = MintType.label(fonts).copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(MintColors.Line),
                ) {
                    Box(Modifier.fillMaxWidth(bar).height(2.dp).background(accent))
                }
            }
        }
    }
}

private val COVER_W = 36.dp
private val COVER_H = 52.dp
private const val PRESS = 0.97f
private const val BAR_MS = 420

/** The digits of a count, so the row measures them in the face they are drawn in. */
@Composable
internal fun countStyle(): TextStyle =
    MintType
        .label(
            LocalMintFonts.current,
        ).copy(fontSize = 10.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = MintColors.Ink)

/**
 * The count on the Library item: a small pill of the accent that springs in when there is something new. [fit] is how much of the
 * pill the row has room for (see [TabRowFit]): the whole pill, one with narrow padding, or a bare dot. [onAccent] inverts it, for a
 * row that is itself filled with the accent.
 */
@Composable
internal fun CountBadge(
    count: Int,
    modifier: Modifier = Modifier,
    fit: BadgeFit = BadgeFit.Pill,
    onAccent: Boolean = false,
) {
    val accent = LocalMintAccent.current
    val reduce = LocalReduceMotion.current
    // The last count above zero is kept while the pill shrinks away.
    val kept = remember { intArrayOf(0) }
    if (count > 0) kept[0] = count
    val scale by animateFloatAsState(
        if (count > 0) 1f else 0f,
        if (reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "badge",
    )
    if (scale > 0.01f) {
        val dot = fit == BadgeFit.Dot
        val sized =
            if (dot) {
                Modifier.size(TabRowFit.DOT_DP.dp)
            } else {
                Modifier.height(TabRowFit.PILL_HEIGHT_DP.dp).widthIn(min = TabRowFit.PILL_HEIGHT_DP.dp)
            }
        val pad = if (fit == BadgeFit.Compact) TabRowFit.COMPACT_PAD_DP else TabRowFit.PILL_PAD_DP
        Box(
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = scale.coerceAtMost(1f)
                }.then(sized)
                .background(if (onAccent) MintColors.Ink else accent, CircleShape)
                .padding(horizontal = if (dot) 0.dp else pad.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!dot) {
                BasicText(
                    SidebarSections.badgeText(kept[0]),
                    style = countStyle().copy(color = if (onAccent) accent else MintColors.Ink),
                    maxLines = 1, // text-fit: ok a sidebar label that is one line by design
                    softWrap = false, // text-fit: ok a sidebar label that is one line by design
                )
            }
        }
    }
}

/** The account at the foot of the sidebar: the picture and the name when signed in, a Sign in row when not. */
@Composable
internal fun ProfileSection(
    footer: ProfileFooter,
    rail: Boolean,
    labels: Float,
    onOpen: () -> Unit,
) {
    if (footer == ProfileFooter.Hidden) return
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(12.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val wash by animateFloatAsState(if (hovered) 0.05f else 0f, tween(Motion.HOVER_MS), label = "profileWash")
    val press by animateFloatAsState(if (pressed) PRESS else 1f, tween(Motion.HOVER_MS), label = "profilePress")
    val signedIn = footer as? ProfileFooter.SignedIn
    val label = signedIn?.name ?: "Sign in"
    HoverTip(if (signedIn != null) "$label, your profile" else "Sign in to sync your library") {
        Row(
            Modifier
                .arrive(delayMillis = ARRIVE_DELAY_MS)
                .fillMaxWidth()
                .height(48.dp)
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }.clip(shape)
                .drawBehind { drawRect(MintColors.Bone.copy(alpha = wash)) }
                .hoverable(source)
                .pointerHoverIcon(PointerIcon.Hand)
                .focusRing(source, shape)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onOpen)
                .semantics { contentDescription = if (signedIn != null) "Your profile, $label" else "Sign in" }
                .padding(horizontal = if (rail) 0.dp else 6.dp),
            horizontalArrangement = if (rail) Arrangement.Center else Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (signedIn != null) {
                AvatarDisc(signedIn.avatarUrl, AccountRules.initialOf(signedIn.name), AVATAR)
            } else {
                Icon(Icons.Outlined.AccountCircle, null, Modifier.size(AVATAR), tint = if (hovered) MintColors.Bone else MintColors.Dim)
            }
            if (!rail) {
                Column(Modifier.weight(1f).graphicsLayer { alpha = labels }) {
                    BasicText(
                        label,
                        style = MintType.title(fonts).copy(fontSize = 14.sp, lineHeight = 18.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        signedIn?.handle?.let { "@$it" } ?: "Sync your library",
                        style = MintType.label(fonts).copy(fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val AVATAR = 30.dp
private const val ARRIVE_DELAY_MS = 120
