package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.SeasonMine
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cf_season_active
import moe.boundless.ui.app.resources.cf_season_chapters
import moe.boundless.ui.app.resources.cf_season_close
import moe.boundless.ui.app.resources.cf_season_days_value
import moe.boundless.ui.app.resources.cf_season_ended_eyebrow
import moe.boundless.ui.app.resources.cf_season_ended_title
import moe.boundless.ui.app.resources.cf_season_medal_note
import moe.boundless.ui.app.resources.cf_season_none_placed
import moe.boundless.ui.app.resources.cf_season_place_note
import moe.boundless.ui.app.resources.cf_season_share
import moe.boundless.ui.app.resources.cf_season_show_frame
import moe.boundless.ui.app.resources.cf_season_you
import moe.boundless.ui.app.resources.cf_season_your_part
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * The season ended screen, once per season over the Community home: the month, the top three guilds in gold, silver and bronze,
 * the reader's own part, and a Close button that stays at the bottom. Nothing here loops. Every number is the server's.
 */
@Composable
internal fun SeasonEndedScreen(
    result: SeasonResult,
    options: CommunityOptions,
    onDismiss: () -> Unit,
    onOpenGuild: (slug: String?) -> Unit,
    contentPadding: PaddingValues,
    animate: Boolean,
) {
    LocalBackHandler.current(true, onDismiss)
    val mine = result.mine
    val winners = result.winners.take(3)
    val month = options.monthName(result.season).orEmpty()
    Box(
        Modifier
            .fillMaxSize()
            .background(MintColors.Page)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding())
            .testTag(CommunityHomeTags.SEASON_ENDED),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(
                        1f,
                    ).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MintMetrics.Gutter, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MonoLabel(stringResource(Res.string.cf_season_ended_eyebrow, month))
                    FittedHeadline(
                        stringResource(Res.string.cf_season_ended_title),
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        largest = 56.sp,
                        animate = animate,
                    )
                }
                if (winners.isNotEmpty()) {
                    Podium(winners, mine?.rank, animate)
                } else {
                    MintBody(stringResource(Res.string.cf_season_none_placed), Modifier.padding(horizontal = 24.dp))
                }
                if (mine != null) {
                    if (winners.isNotEmpty()) {
                        BasicText(
                            stringResource(
                                if (mine.medal !=
                                    null
                                ) {
                                    Res.string.cf_season_medal_note
                                } else {
                                    Res.string.cf_season_place_note
                                },
                                mine.rank,
                            ),
                            Modifier.padding(horizontal = 14.dp),
                            style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone, textAlign = TextAlign.Center),
                        )
                    }
                    YourPart(mine)
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (mine?.medal !=
                    null
                ) {
                    MintTextAction(stringResource(Res.string.cf_season_show_frame), { onOpenGuild(null) }, tone = MintTone.Accent)
                }
                MintButton(
                    stringResource(Res.string.cf_season_close),
                    onDismiss,
                    Modifier.fillMaxWidth().testTag(CommunityHomeTags.SEASON_CLOSE),
                )
            }
        }
    }
}

// Three framed guild cards, first to third, each in the metal of its place.
@Composable
private fun Podium(
    winners: List<GuildCard>,
    mineRank: Int?,
    animate: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        winners.forEachIndexed { index, guild -> WinnerCard(guild, index + 1, mineRank == index + 1, animate, Modifier.weight(1f)) }
        // A short list keeps the cards the width they would have, so a lone winner is not stretched across the page.
        repeat(3 - winners.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun WinnerCard(
    guild: GuildCard,
    place: Int,
    mine: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val medal = medalOfPlace(place)
    val shape = RoundedCornerShape(4.dp)
    val frame = medal?.let { Brush.linearGradient(CommunityPalette.metal(it)) }
    Column(
        modifier
            .then(if (frame != null) Modifier.border(2.dp, frame, shape) else Modifier.border(1.dp, MintColors.Line, shape))
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoardNumeral(place, size = 44.sp, filled = true, animate = animate)
        BannerSwatch(guild.look, Modifier.size(44.dp))
        BasicText(
            guild.name,
            style = MintType.title(fonts).copy(color = MintColors.Bone, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        GuildTagPill(guild.tag, guild.look)
        if (mine) TonePill(stringResource(Res.string.cf_season_you), CommunityPalette.Ok, filled = true)
    }
}

@Composable
private fun YourPart(mine: SeasonMine) {
    val shape = RoundedCornerShape(4.dp)
    Column(Modifier.fillMaxWidth().border(1.dp, MintColors.Line, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MonoLabel(stringResource(Res.string.cf_season_your_part))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Stat(mine.chapters.toString(), stringResource(Res.string.cf_season_chapters), Modifier.weight(1f))
            Stat(
                stringResource(Res.string.cf_season_days_value, mine.activeDays),
                stringResource(Res.string.cf_season_active),
                Modifier.weight(1f),
            )
            Stat(shareText(mine.shareOfPoints), stringResource(Res.string.cf_season_share), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(modifier) {
        BasicText(value, style = MintType.title(fonts).copy(color = MintColors.Bone, fontWeight = FontWeight.Bold), maxLines = 1)
        BasicText(label, style = mintNote(fonts))
    }
}
