package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.TitleShare
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.shares.ShareCardDestination
import moe.boundless.feature.social.shares.ShareCardEvent
import moe.boundless.feature.social.shares.ShareCardUiState
import moe.boundless.feature.social.shares.ShareInboxDestination
import moe.boundless.feature.social.shares.ShareInboxEvent
import moe.boundless.feature.social.shares.ShareInboxUiState
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cf_show_more
import moe.boundless.ui.app.resources.cf_signed_out_body
import moe.boundless.ui.app.resources.cf_signed_out_title
import moe.boundless.ui.app.resources.cs_cancel
import moe.boundless.ui.app.resources.cs_card_add
import moe.boundless.ui.app.resources.cs_card_covered
import moe.boundless.ui.app.resources.cs_card_find
import moe.boundless.ui.app.resources.cs_card_from
import moe.boundless.ui.app.resources.cs_card_hidden
import moe.boundless.ui.app.resources.cs_card_in_library
import moe.boundless.ui.app.resources.cs_card_less
import moe.boundless.ui.app.resources.cs_card_missing
import moe.boundless.ui.app.resources.cs_card_more
import moe.boundless.ui.app.resources.cs_card_no_synopsis
import moe.boundless.ui.app.resources.cs_card_on
import moe.boundless.ui.app.resources.cs_card_open
import moe.boundless.ui.app.resources.cs_card_reveal
import moe.boundless.ui.app.resources.cs_card_save_failed
import moe.boundless.ui.app.resources.cs_card_start
import moe.boundless.ui.app.resources.cs_card_title
import moe.boundless.ui.app.resources.cs_card_title_sent
import moe.boundless.ui.app.resources.cs_card_to
import moe.boundless.ui.app.resources.cs_chapters
import moe.boundless.ui.app.resources.cs_days_left
import moe.boundless.ui.app.resources.cs_empty_in_body
import moe.boundless.ui.app.resources.cs_empty_in_title
import moe.boundless.ui.app.resources.cs_empty_out_body
import moe.boundless.ui.app.resources.cs_empty_out_title
import moe.boundless.ui.app.resources.cs_from
import moe.boundless.ui.app.resources.cs_kind_comic
import moe.boundless.ui.app.resources.cs_kind_novel
import moe.boundless.ui.app.resources.cs_new
import moe.boundless.ui.app.resources.cs_received
import moe.boundless.ui.app.resources.cs_remove
import moe.boundless.ui.app.resources.cs_remove_body
import moe.boundless.ui.app.resources.cs_remove_title
import moe.boundless.ui.app.resources.cs_sent
import moe.boundless.ui.app.resources.cs_take_back
import moe.boundless.ui.app.resources.cs_take_back_body
import moe.boundless.ui.app.resources.cs_take_back_title
import moe.boundless.ui.app.resources.cs_title
import moe.boundless.ui.app.resources.cs_to
import moe.boundless.ui.app.share.lineText
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Test tags of the share pages. */
public object ShareTags {
    public const val INBOX: String = "share_inbox"
    public const val ITEM: String = "share_item"
    public const val CARD: String = "share_card"
    public const val START: String = "share_start"
    public const val FIND: String = "share_find"
    public const val ADD: String = "share_add"
    public const val OPEN: String = "share_open"
    public const val REMOVE: String = "share_remove"
    public const val COVER: String = "share_cover"
}

/** Where an opened card leads. The host maps these onto its own stack. */
public class ShareNav(
    /** A title's page; [resume] asks the page to continue once its chapters are known. */
    public val openSeries: (SeriesRef, resume: Boolean) -> Unit,
    /** Search with [title], for a source the reader does not have. */
    public val searchFor: (title: String) -> Unit,
)

private const val SYNOPSIS_LINES = 4
private const val SYNOPSIS_FOLD = 160

/**
 * Shared With You in Mint: Received and Sent, a row for each card, and the opened card over the page. [card] draws the opened card
 * over the holder its host makes for it, and gets what to call when it closes.
 */
@Composable
public fun ShareInboxScreen(
    state: ShareInboxUiState,
    onEvent: (ShareInboxEvent) -> Unit,
    onBack: () -> Unit,
    card: @Composable (share: TitleShare, box: ShareBox, close: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    // The open card is kept as ids, so it is looked up in the state and a refresh never leaves a stale copy.
    var cardId by remember { mutableStateOf<String?>(null) }
    var cardBox by remember { mutableStateOf(ShareBox.In) }
    val request = state.navRequest
    LaunchedEffect(request?.id) {
        if (request != null) {
            val destination = request.destination
            if (destination is ShareInboxDestination.OpenCard) {
                cardId = destination.share.id
                cardBox = destination.box
            }
            onEvent(ShareInboxEvent.NavHandled(request.id))
        }
    }
    val open = cardId?.let { id -> state.items.firstOrNull { it.id == id } }
    Box(modifier.fillMaxSize()) {
        ShareInboxPage(state, onEvent, onBack, contentPadding, animate)
        if (open != null) {
            card(open, cardBox) {
                cardId = null
                onEvent(ShareInboxEvent.Refresh)
            }
        }
    }
}

@Composable
private fun ShareInboxPage(
    state: ShareInboxUiState,
    onEvent: (ShareInboxEvent) -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    animate: Boolean,
) {
    val error = state.error?.takeIf { state.phase == SocialPhase.Ready }?.let { communityErrorText(it) }
    val boxes = remember { listOf(ShareBox.In, ShareBox.Out) }
    val received = stringResource(Res.string.cs_received)
    val sent = stringResource(Res.string.cs_sent)
    CommunityPage(
        title = stringResource(Res.string.cs_title),
        onBack = onBack,
        modifier = Modifier.testTag(ShareTags.INBOX),
        contentPadding = contentPadding,
        animate = animate,
        notice = error,
        noticeIsError = true,
        onNoticeShown = { onEvent(ShareInboxEvent.DismissError) },
    ) {
        MonoTabs(
            boxes,
            state.box,
            { if (it == ShareBox.In) received else sent },
            { onEvent(ShareInboxEvent.SetBox(it)) },
            Modifier.padding(top = 8.dp, bottom = 8.dp),
        )
        when {
            state.phase == SocialPhase.Loading -> {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
            }

            state.phase == SocialPhase.Failed -> {
                if (state.error is CommunityError.Unauthorized) {
                    QuietNote(stringResource(Res.string.cf_signed_out_title), stringResource(Res.string.cf_signed_out_body))
                } else {
                    CommunityFailure(state.error, { onEvent(ShareInboxEvent.Refresh) })
                }
            }

            state.items.isEmpty() -> {
                val received = state.box == ShareBox.In
                QuietNote(
                    stringResource(if (received) Res.string.cs_empty_in_title else Res.string.cs_empty_out_title),
                    stringResource(if (received) Res.string.cs_empty_in_body else Res.string.cs_empty_out_body),
                )
            }

            else -> {
                state.items.forEachIndexed { index, share ->
                    if (index > 0) Hairline()
                    ShareItem(share, state.box, onEvent, animate)
                }
                if (state.more) {
                    MintTextAction(
                        stringResource(Res.string.cf_show_more),
                        { onEvent(ShareInboxEvent.LoadMore) },
                        Modifier.padding(top = 8.dp),
                        tone = MintTone.Accent,
                        enabled = !state.loadingMore,
                    )
                }
            }
        }
    }
}

/** One card of the list: cover, title, who, their line and the days left, with Remove at the end. */
@Composable
private fun ShareItem(
    share: TitleShare,
    box: ShareBox,
    onEvent: (ShareInboxEvent) -> Unit,
    animate: Boolean,
) {
    val fonts = LocalMintFonts.current
    val received = box == ShareBox.In
    val other = if (received) share.from else share.to
    val name = other.displayName.ifBlank { other.username }
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    val days = share.daysLeft(now)
    var confirm by remember(share.id) { mutableStateOf(false) }
    if (confirm) {
        ShareConfirm(received, animate, { onEvent(ShareInboxEvent.Remove(share.id)) }) { confirm = false }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(ShareTags.ITEM)
            .clickable { onEvent(ShareInboxEvent.Open(share.id)) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ShareThumb(share.cover, share.title, Modifier.width(56.dp), blurred = share.mature())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                share.title,
                style = MintType.title(fonts).copy(color = MintColors.Bone),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                stringResource(if (received) Res.string.cs_from else Res.string.cs_to, name),
                style = mintNote(fonts),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                stringResource(lineText(share.line)),
                style = MintType.body(fonts).copy(color = LocalMintAccentColor(), fontSize = 13.sp, lineHeight = 18.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (received && !share.isOpened) TonePill(stringResource(Res.string.cs_new), LocalMintAccentColor(), filled = true)
                BasicText(pluralStringResource(Res.plurals.cs_days_left, days, days), style = mintNote(fonts), maxLines = 1)
            }
        }
        MintTextAction(
            stringResource(if (received) Res.string.cs_remove else Res.string.cs_take_back),
            { confirm = true },
            tone = MintTone.Dim,
        )
    }
}

@Composable
private fun LocalMintAccentColor() = moe.boundless.ui.mint.LocalMintAccent.current

private fun TitleShare.mature(): Boolean = rating != null && rating != ContentRating.Unknown

@Composable
private fun ShareConfirm(
    received: Boolean,
    animate: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MintDialog(
        stringResource(if (received) Res.string.cs_remove_title else Res.string.cs_take_back_title),
        onDismiss,
        message = stringResource(if (received) Res.string.cs_remove_body else Res.string.cs_take_back_body),
        animate = animate,
    ) {
        MintTextAction(stringResource(Res.string.cs_cancel), onDismiss)
        MintTextAction(
            stringResource(if (received) Res.string.cs_remove else Res.string.cs_take_back),
            {
                onDismiss()
                onConfirm()
            },
            tone = MintTone.Error,
        )
    }
}

/** A cover, or the first letter of the title on the raised ground when there is none. */
@Composable
internal fun ShareThumb(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    blurred: Boolean = false,
) {
    val cover = LocalCover.current
    Box(
        modifier.aspectRatio(COVER_ASPECT).clip(RoundedCornerShape(2.dp)).background(MintColors.Raised),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNullOrBlank()) {
            BasicText(title.take(1).uppercase(), style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Dim), maxLines = 1)
        } else {
            cover(ImageRef(url), blurred, Modifier.fillMaxSize())
        }
    }
}

private const val COVER_ASPECT = 2f / 3f

/**
 * The opened card in Mint: cover, who sent it and their line like a quote, the days left, the synopsis, then the buttons. It covers
 * the page it opens over, so it takes the back gesture itself.
 */
@Composable
public fun ShareCardScreen(
    state: ShareCardUiState,
    onEvent: (ShareCardEvent) -> Unit,
    nav: ShareNav,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    LocalBackHandler.current(true, onClose)
    val request = state.navRequest
    LaunchedEffect(request?.id) {
        if (request != null) {
            when (val destination = request.destination) {
                is ShareCardDestination.OpenSeries -> nav.openSeries(destination.series, destination.resume)
                is ShareCardDestination.SearchFor -> nav.searchFor(destination.title)
                ShareCardDestination.Close -> onClose()
            }
            onEvent(ShareCardEvent.NavHandled(request.id))
        }
    }
    val share = state.share
    val received = state.box == ShareBox.In
    val other = if (received) share.from else share.to
    val otherName = other.displayName.ifBlank { other.username }
    val error = state.error
    val notice =
        when {
            error != null -> communityErrorText(error)
            state.saveFailed -> stringResource(Res.string.cs_card_save_failed)
            else -> null
        }
    var revealed by remember(share.id) { mutableStateOf(false) }
    val veiled = state.blurred && !revealed
    CommunityPage(
        title = stringResource(if (received) Res.string.cs_card_title else Res.string.cs_card_title_sent),
        onBack = onClose,
        modifier = modifier.testTag(ShareTags.CARD),
        contentPadding = contentPadding,
        animate = animate,
        notice = notice,
        noticeIsError = true,
        onNoticeShown = { onEvent(ShareCardEvent.DismissError) },
    ) {
        if (state.hidden) {
            QuietNote(stringResource(Res.string.cs_card_hidden), null)
        } else {
            CardHero(state, veiled) { revealed = true }
            SenderBlock(state, otherName, received, other)
            ShareQuote(stringResource(lineText(share.line)), Modifier.fillMaxWidth().padding(top = 18.dp))
            Synopsis(share.synopsis, veiled)
        }
        CardButtons(state, onEvent, received, animate)
    }
}

/** The large cover, covered until tapped when the content rules say blur, then the title and what the source said about it. */
@Composable
private fun CardHero(
    state: ShareCardUiState,
    veiled: Boolean,
    onReveal: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val share = state.share
    val reveal = stringResource(Res.string.cs_card_reveal)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .widthIn(max = 220.dp)
                .fillMaxWidth(0.62f)
                .testTag(ShareTags.COVER)
                .then(if (veiled) Modifier.clickable(onClickLabel = reveal, onClick = onReveal) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            ShareThumb(share.cover, share.title, Modifier.fillMaxWidth(), blurred = veiled)
            if (veiled) {
                BasicText(
                    reveal,
                    Modifier.padding(12.dp),
                    style = MintType.title(fonts).copy(color = MintColors.Bone, textAlign = TextAlign.Center),
                )
            }
        }
        BasicText(
            share.title,
            style =
                MintType
                    .display(
                        fonts,
                    ).copy(color = MintColors.Bone, fontSize = 26.sp, lineHeight = 30.sp, textAlign = TextAlign.Center),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            cardFacts(share),
            style = mintNote(fonts).copy(textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun cardFacts(share: TitleShare): String {
    val kind = stringResource(if (share.novel) Res.string.cs_kind_novel else Res.string.cs_kind_comic)
    val parts = mutableListOf(kind, share.sourceName)
    share.chapterCount?.takeIf { it > 0 }?.let { parts += pluralStringResource(Res.plurals.cs_chapters, it, it) }
    return parts.filter { it.isNotBlank() }.joinToString(" · ")
}

/** The other reader's avatar and name, and the days left. */
@Composable
private fun SenderBlock(
    state: ShareCardUiState,
    name: String,
    received: Boolean,
    other: moe.boundless.core.model.community.Person,
) {
    val fonts = LocalMintFonts.current
    Row(
        Modifier.fillMaxWidth().padding(top = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PersonAvatar(other, size = 44.dp)
        Column(Modifier.weight(1f)) {
            BasicText(
                if (received) stringResource(Res.string.cs_card_from, name) else stringResource(Res.string.cs_card_to, name),
                style = MintType.title(fonts).copy(color = MintColors.Bone),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(stringResource(Res.string.cs_card_on, state.share.sourceName), style = mintNote(fonts), maxLines = 1)
        }
        TonePill(
            pluralStringResource(Res.plurals.cs_days_left, state.daysLeft, state.daysLeft),
            if (state.daysLeft <= 1) CommunityPalette.Warn else MintColors.Dim,
            filled = true,
        )
    }
}

/** A line in display type with a large opening quote mark, the way a quote is set. */
@Composable
internal fun ShareQuote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(modifier) {
        BasicText(
            "“",
            style =
                MintType
                    .display(
                        fonts,
                    ).copy(color = moe.boundless.ui.mint.LocalMintAccent.current, fontSize = 64.sp, lineHeight = 56.sp),
            maxLines = 1,
        )
        BasicText(
            text,
            style = MintType.display(fonts).copy(color = MintColors.Bone, fontSize = 24.sp, lineHeight = 28.sp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Synopsis(
    text: String,
    covered: Boolean,
) {
    val fonts = LocalMintFonts.current
    var open by remember { mutableStateOf(false) }
    val body =
        if (covered) {
            stringResource(Res.string.cs_card_covered)
        } else {
            text.ifBlank { stringResource(Res.string.cs_card_no_synopsis) }
        }
    val long = !covered && body.length > SYNOPSIS_FOLD
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        BasicText(
            body,
            style = MintType.body(fonts).copy(color = MintColors.Body),
            maxLines = if (open) Int.MAX_VALUE else SYNOPSIS_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        if (long) {
            MintTextAction(
                stringResource(if (open) Res.string.cs_card_less else Res.string.cs_card_more),
                { open = !open },
                tone = MintTone.Accent,
            )
        }
    }
}

@Composable
private fun CardButtons(
    state: ShareCardUiState,
    onEvent: (ShareCardEvent) -> Unit,
    received: Boolean,
    animate: Boolean,
) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) ShareConfirm(received, animate, { onEvent(ShareCardEvent.Remove) }) { confirm = false }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!state.hidden) {
            if (state.sourceAvailable) {
                MintButton(
                    stringResource(Res.string.cs_card_start),
                    { onEvent(ShareCardEvent.StartReading) },
                    Modifier.fillMaxWidth().testTag(ShareTags.START),
                )
            } else {
                BasicText(
                    stringResource(Res.string.cs_card_missing, state.share.sourceName),
                    style = mintNote(LocalMintFonts.current),
                )
                MintButton(
                    stringResource(Res.string.cs_card_find),
                    { if (state.canFind) onEvent(ShareCardEvent.FindInSources) },
                    Modifier.fillMaxWidth().testTag(ShareTags.FIND),
                )
            }
            if (state.adding) {
                MintSpinner(size = 22.dp)
            } else {
                MintTextAction(
                    stringResource(if (state.inLibrary) Res.string.cs_card_in_library else Res.string.cs_card_add),
                    { onEvent(ShareCardEvent.AddToLibrary) },
                    Modifier.testTag(ShareTags.ADD),
                    tone = MintTone.Accent,
                    enabled = !state.inLibrary,
                )
            }
            MintTextAction(
                stringResource(Res.string.cs_card_open),
                { onEvent(ShareCardEvent.OpenTitle) },
                Modifier.testTag(ShareTags.OPEN),
                enabled = state.sourceAvailable,
            )
        }
        MintTextAction(
            stringResource(if (received) Res.string.cs_remove else Res.string.cs_take_back),
            { confirm = true },
            Modifier.testTag(ShareTags.REMOVE),
            tone = MintTone.Error,
            enabled = !state.removing,
        )
    }
}
