package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardEntry
import moe.boundless.feature.settings.leaderboard.LeaderboardEvent
import moe.boundless.feature.settings.leaderboard.LeaderboardPhase
import moe.boundless.feature.settings.leaderboard.LeaderboardUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cm_lb_cat_chapters
import moe.boundless.ui.app.resources.cm_lb_cat_discord
import moe.boundless.ui.app.resources.cm_lb_cat_streak
import moe.boundless.ui.app.resources.cm_lb_cat_time
import moe.boundless.ui.app.resources.cm_lb_empty
import moe.boundless.ui.app.resources.cm_lb_empty_body
import moe.boundless.ui.app.resources.cm_lb_failed
import moe.boundless.ui.app.resources.cm_lb_more
import moe.boundless.ui.app.resources.cm_lb_private
import moe.boundless.ui.app.resources.cm_lb_retry
import moe.boundless.ui.app.resources.cm_lb_title
import moe.boundless.ui.app.resources.cm_lb_you
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Leaderboards page. */
public object LeaderboardTags {
    public const val SCREEN: String = "leaderboard_screen"
    public const val ME: String = "leaderboard_me"
    public const val MORE: String = "leaderboard_more"
    public const val RETRY: String = "leaderboard_retry"
    public const val EMPTY: String = "leaderboard_empty"

    public fun category(name: String): String = "leaderboard_category_$name"

    public fun period(key: String): String = "leaderboard_period_$key"
}

/**
 * The Leaderboards page in Mint: a tab for each board and window, the reader's own place, the podium and the rows, with Show more
 * while the board holds rows that are not loaded.
 */
@Composable
public fun LeaderboardScreen(
    state: LeaderboardUiState,
    onEvent: (LeaderboardEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val labels = LeaderboardCategory.entries.associateWith { categoryLabel(it) }
    MintSettingsPage(stringResource(Res.string.cm_lb_title), onBack, modifier.testTag(LeaderboardTags.SCREEN), contentPadding, animate) {
        MonoTabs(
            LeaderboardCategory.entries,
            state.category,
            { labels.getValue(it) },
            { onEvent(LeaderboardEvent.SelectCategory(it)) },
            Modifier.padding(top = 8.dp),
            scrollable = true,
            tabModifier = { Modifier.testTag(LeaderboardTags.category(it.name)) },
        )
        if (state.periods.size > 1) {
            val byKey = state.periods.associate { it.key to it.label }
            MonoTabs(
                state.periods.map { it.key },
                state.periodKey,
                { byKey[it].orEmpty() },
                { onEvent(LeaderboardEvent.SelectPeriod(it)) },
                Modifier.padding(top = 4.dp),
                scrollable = true,
                tabModifier = { Modifier.testTag(LeaderboardTags.period(it)) },
            )
        }
        state.me?.let { me ->
            MintSection(stringResource(Res.string.cm_lb_you))
            EntryRow(me, highlight = true, Modifier.testTag(LeaderboardTags.ME))
        }
        when (state.phase) {
            LeaderboardPhase.Loading -> {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
            }

            LeaderboardPhase.Failed -> {
                QuietNote(stringResource(Res.string.cm_lb_failed), state.failure)
                MintButton(
                    stringResource(Res.string.cm_lb_retry),
                    { onEvent(LeaderboardEvent.Refresh) },
                    Modifier.testTag(LeaderboardTags.RETRY),
                )
            }

            LeaderboardPhase.Ready -> {
                if (state.entries.isEmpty()) {
                    QuietNote(
                        stringResource(Res.string.cm_lb_empty),
                        stringResource(Res.string.cm_lb_empty_body),
                        Modifier.testTag(LeaderboardTags.EMPTY),
                    )
                } else {
                    Podium(state.entries.take(3), state.me?.position)
                    Column(Modifier.padding(top = 12.dp)) {
                        state.entries.drop(3).forEach { entry ->
                            Hairline()
                            EntryRow(entry, highlight = entry.position == state.me?.position)
                        }
                    }
                    if (state.canLoadMore) {
                        MintTextAction(
                            stringResource(Res.string.cm_lb_more),
                            { onEvent(LeaderboardEvent.LoadMore) },
                            Modifier.padding(top = 8.dp).testTag(LeaderboardTags.MORE),
                            tone = MintTone.Accent,
                            enabled = !state.loadingMore,
                        )
                    }
                    state.failure?.let { BasicText(it, Modifier.padding(top = 8.dp), style = mintNote(LocalMintFonts.current)) }
                }
                BasicText(
                    stringResource(Res.string.cm_lb_private),
                    Modifier.padding(top = 16.dp),
                    style = mintNote(LocalMintFonts.current),
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(category: LeaderboardCategory): String =
    stringResource(
        when (category) {
            LeaderboardCategory.Discord -> Res.string.cm_lb_cat_discord
            LeaderboardCategory.Chapters -> Res.string.cm_lb_cat_chapters
            LeaderboardCategory.Time -> Res.string.cm_lb_cat_time
            LeaderboardCategory.Streak -> Res.string.cm_lb_cat_streak
        },
    )

/** First, second and third on pillars, the winner in the middle and tallest. */
@Composable
private fun Podium(
    entries: List<LeaderboardEntry>,
    mine: Int?,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(1, 0, 2).forEach { index ->
            val entry = entries.getOrNull(index)
            if (entry == null) {
                Spacer(Modifier.weight(1f))
            } else {
                PodiumColumn(entry, index, entry.position == mine, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PodiumColumn(
    entry: LeaderboardEntry,
    place: Int,
    isMine: Boolean,
    modifier: Modifier,
) {
    val fonts = LocalMintFonts.current
    val medal = listOf(MintColors.Gold, MintColors.Bone, MintColors.Body)[place]
    val avatar = if (place == 0) 76.dp else 60.dp
    val pillar = listOf(124.dp, 92.dp, 70.dp)[place]
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RoundAvatar(
            entry.avatarUrl,
            entry.name,
            avatar,
            Modifier.border(if (place == 0) 3.dp else 2.dp, medal, CircleShape),
        )
        BasicText(
            entry.name,
            style = MintType.title(fonts).copy(textAlign = TextAlign.Center, fontSize = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            entry.valueLabel.mintCaps(),
            style = MintType.label(fonts).copy(color = if (isMine) MintColors.Gold else MintColors.Dim, textAlign = TextAlign.Center),
            maxLines = 1,
        )
        val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(pillar)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(medal.copy(alpha = 0.4f), medal.copy(alpha = 0.04f))))
                .border(1.dp, medal.copy(alpha = 0.6f), shape),
            contentAlignment = Alignment.TopCenter,
        ) {
            BasicText(
                "${place + 1}",
                Modifier.padding(top = 8.dp),
                style =
                    MintType.display(fonts).copy(
                        color = medal,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (place == 0) 44.sp else 34.sp,
                    ),
            )
        }
    }
}

@Composable
private fun EntryRow(
    entry: LeaderboardEntry,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val tint = entry.badgeColorHex?.let(::parseHex)
    Row(
        modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MonoLabel("#${entry.position}", Modifier.width(44.dp), color = MintColors.Gold)
        RoundAvatar(entry.avatarUrl, entry.name, 40.dp)
        Column(Modifier.weight(1f)) {
            BasicText(entry.name, style = MintType.title(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(entry.badgeName, entry.secondary).joinToString(" · ")
            if (line.isNotEmpty()) {
                BasicText(
                    line,
                    style = mintNote(fonts).copy(color = tint ?: MintColors.Dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BasicText(
            entry.valueLabel,
            style = MintType.title(fonts).copy(color = if (highlight) MintColors.Gold else MintColors.Bone),
            maxLines = 1,
        )
    }
}

/** A badge colour such as `#RRGGBB`, or null when it is not one. */
internal fun parseHex(hex: String): Color? {
    val clean = hex.removePrefix("#")
    val value = if (clean.length == HEX_LENGTH) clean.toLongOrNull(HEX_RADIX) else null
    return value?.let { Color(it or OPAQUE) }
}

private const val HEX_LENGTH = 6
private const val HEX_RADIX = 16
private const val OPAQUE = 0xFF000000L
