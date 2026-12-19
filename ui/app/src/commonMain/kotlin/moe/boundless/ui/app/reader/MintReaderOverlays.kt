package moe.boundless.ui.app.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.data.tts.ListenStatus
import moe.boundless.feature.reader.ChapterArrival
import moe.boundless.feature.reader.IncognitoAsk
import moe.boundless.feature.reader.IncognitoChoice
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderToast
import moe.boundless.feature.reader.comic.input.AutoPlayKind
import moe.boundless.feature.reader.comic.input.AutoPlayMenu
import moe.boundless.feature.reader.comic.input.AutoPlayPreset
import moe.boundless.feature.reader.listen.ListenUi
import moe.boundless.feature.reader.translation.TranslationPrompt
import moe.boundless.feature.reader.translation.TranslationUi
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rover_autoplay_every
import moe.boundless.ui.app.resources.rover_autoplay_fast
import moe.boundless.ui.app.resources.rover_autoplay_faster
import moe.boundless.ui.app.resources.rover_autoplay_medium
import moe.boundless.ui.app.resources.rover_autoplay_off
import moe.boundless.ui.app.resources.rover_autoplay_pause
import moe.boundless.ui.app.resources.rover_autoplay_play
import moe.boundless.ui.app.resources.rover_autoplay_slow
import moe.boundless.ui.app.resources.rover_autoplay_slower
import moe.boundless.ui.app.resources.rover_autoplay_speed
import moe.boundless.ui.app.resources.rover_floating_auto_scroll
import moe.boundless.ui.app.resources.rover_floating_download_chapter
import moe.boundless.ui.app.resources.rover_floating_jump_to_page
import moe.boundless.ui.app.resources.rover_floating_reader_settings
import moe.boundless.ui.app.resources.rover_floating_rotate_screen
import moe.boundless.ui.app.resources.rover_floating_share_page
import moe.boundless.ui.app.resources.rover_floating_stop
import moe.boundless.ui.app.resources.rover_incognito_always
import moe.boundless.ui.app.resources.rover_incognito_body
import moe.boundless.ui.app.resources.rover_incognito_never
import moe.boundless.ui.app.resources.rover_incognito_not_now
import moe.boundless.ui.app.resources.rover_incognito_read
import moe.boundless.ui.app.resources.rover_incognito_title
import moe.boundless.ui.app.resources.rover_listen_pause
import moe.boundless.ui.app.resources.rover_listen_play
import moe.boundless.ui.app.resources.rover_listen_preparing
import moe.boundless.ui.app.resources.rover_listen_stop
import moe.boundless.ui.app.resources.rover_pack_and
import moe.boundless.ui.app.resources.rover_pack_body
import moe.boundless.ui.app.resources.rover_pack_cancel
import moe.boundless.ui.app.resources.rover_pack_download
import moe.boundless.ui.app.resources.rover_pack_title
import moe.boundless.ui.app.resources.rover_trans_all_done
import moe.boundless.ui.app.resources.rover_trans_done
import moe.boundless.ui.app.resources.rover_trans_fewer
import moe.boundless.ui.app.resources.rover_trans_into
import moe.boundless.ui.app.resources.rover_trans_more
import moe.boundless.ui.app.resources.rover_trans_needs_pack
import moe.boundless.ui.app.resources.rover_trans_now
import moe.boundless.ui.app.resources.rover_trans_off
import moe.boundless.ui.app.resources.rover_trans_whole
import moe.boundless.ui.app.resources.rover_trans_working
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the reader overlays. */
public object ReaderOverlayTags {
    public const val TOAST: String = "reader_toast"
    public const val ARRIVAL: String = "reader_arrival"
    public const val FLOATING: String = "reader_floating"
    public const val INFO_BAR: String = "reader_info_bar"
    public const val STATUS_FOOTER: String = "reader_status_footer"
    public const val READ_ALOUD: String = "reader_read_aloud"
    public const val AUTOPLAY_MENU: String = "reader_autoplay_menu"
    public const val TRANSLATION_MENU: String = "reader_translation_menu"
    public const val INCOGNITO: String = "incognito_ask"
    public const val PACK_PROMPT: String = "translation_prompt"
    public const val PACK_DOWNLOAD: String = "translation_prompt_download"
    public const val PACK_CANCEL: String = "translation_prompt_cancel"
    public const val PACK_PROGRESS: String = "translation_prompt_progress"

    public fun floating(button: ReaderFloatingButton): String = "reader_floating_${button.name}"

    public fun incognito(choice: IncognitoChoice): String = "incognito_ask_${choice.name}"
}

private val PANEL = RoundedCornerShape(14.dp)

/** The Mint panel the overlays share: raised surface, hairline edge. */
private fun Modifier.mintPanel(): Modifier = background(MintColors.Surface, PANEL).border(1.dp, MintColors.Line, PANEL)

/** The reader's toast: the Mint toast above the dock while the controls show, near the foot while they are hidden. */
@Composable
public fun MintReaderToast(
    toast: ReaderToast?,
    chromeVisible: Boolean,
    onShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val bottom by animateDpAsState(if (chromeVisible) 168.dp else 40.dp)
    MintToast(
        toast?.id,
        toast?.text,
        { toast?.let { onShown(it.id) } },
        modifier.testTag(ReaderOverlayTags.TOAST).padding(bottom = contentPadding.calculateBottomPadding() + bottom),
    )
}

/**
 * The chapter arrival card under the top bar: a mono caption in the accent, the chapter in the title face, and a hairline that runs
 * from where the reader left to where they arrived. It lands, stays a moment and leaves upward, then reports [onShown].
 */
@Composable
public fun MintArrivalCard(
    arrival: ChapterArrival?,
    chromeVisible: Boolean,
    onShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var shown by remember { mutableStateOf<ChapterArrival?>(null) }
    var visible by remember { mutableStateOf(false) }
    val fill = remember { Animatable(0f) }
    val latest by rememberUpdatedState(onShown)
    LaunchedEffect(arrival?.id) {
        val current = arrival
        if (current == null) {
            visible = false
            return@LaunchedEffect
        }
        shown = current
        fill.snapTo(current.barFrom.toFloat())
        visible = true
        launch {
            delay(ARRIVAL_BAR_DELAY_MS)
            fill.animateTo(current.barTo.toFloat(), tween(ARRIVAL_BAR_MS, easing = MintMotion.Ease))
        }
        delay(ARRIVAL_SHOWN_MS)
        visible = false
        delay(ARRIVAL_EXIT_MS.toLong())
        latest(current.id)
    }
    val current = shown ?: return
    val top by animateDpAsState(if (chromeVisible) 92.dp else 16.dp)
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    Box(
        modifier.padding(top = contentPadding.calculateTopPadding() + top, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible,
            enter =
                if (animate) {
                    fadeIn(tween(MintMotion.PRESS_MS)) +
                        slideInVertically(tween(ARRIVAL_EXIT_MS, easing = MintMotion.Ease)) { if (current.forward) it / 2 else -it / 2 }
                } else {
                    fadeIn(tween(0))
                },
            exit = if (animate) fadeOut(tween(ARRIVAL_EXIT_MS)) + slideOutVertically(tween(ARRIVAL_EXIT_MS)) { -it } else fadeOut(tween(0)),
        ) {
            Column(
                Modifier
                    .testTag(ReaderOverlayTags.ARRIVAL)
                    .clearAndSetSemantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "${current.label}, ${current.place}"
                    }.widthIn(max = 420.dp)
                    .mintPanel()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MonoLabel(current.caption, color = accent)
                BasicText(
                    current.label,
                    style = MintType.title(fonts).copy(fontSize = 17.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MintProgressBar(fill.value, Modifier.weight(1f))
                    MonoLabel(current.place)
                }
            }
        }
    }
}

/**
 * The pinned buttons of the comic reader, stacked from the bottom right: mono words on dark pills (Auto, Share, Jump), with the
 * long name beside them when labels are on. Half strength while the controls are hidden. Holding Auto opens its speeds.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
public fun MintFloatingButtons(
    buttons: List<ReaderFloatingButton>,
    autoScrolling: Boolean,
    showLabels: Boolean,
    chromeVisible: Boolean,
    onRun: (ReaderFloatingButton) -> Unit,
    modifier: Modifier = Modifier,
    onHold: (ReaderFloatingButton) -> Unit = {},
    animate: Boolean = true,
) {
    if (buttons.isEmpty()) return
    val alpha by animateFloatAsState(if (chromeVisible) 1f else HIDDEN_ALPHA, tween(if (animate) 200 else 0))
    val haptics = LocalHapticFeedback.current
    val accent = LocalMintAccent.current
    Column(
        modifier.testTag(ReaderOverlayTags.FLOATING).graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (button in buttons) {
            key(button) {
                val label = stringResource(floatingName(button))
                val on = button == ReaderFloatingButton.AutoScroll && autoScrolling
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showLabels) MonoLabel(label, Modifier.mintPanel().padding(horizontal = 10.dp, vertical = 6.dp), MintColors.Bone)
                    Box(
                        Modifier
                            .testTag(ReaderOverlayTags.floating(button))
                            .size(FLOATING_SIZE)
                            .clip(CircleShape)
                            .background(MintColors.Surface, CircleShape)
                            .border(1.dp, if (on) accent else MintColors.Line, CircleShape)
                            .semantics { contentDescription = label }
                            .combinedClickable(
                                role = Role.Button,
                                onClick = { onRun(button) },
                                onLongClick =
                                    if (button == ReaderFloatingButton.AutoScroll) {
                                        {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onHold(button)
                                        }
                                    } else {
                                        null
                                    },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            floatingWord(button, autoScrolling),
                            style =
                                MintType.label(LocalMintFonts.current).copy(
                                    color = if (on) accent else MintColors.Bone,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp,
                                ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun floatingName(button: ReaderFloatingButton): StringResource =
    when (button) {
        ReaderFloatingButton.RotateScreen -> Res.string.rover_floating_rotate_screen
        ReaderFloatingButton.AutoScroll -> Res.string.rover_floating_auto_scroll
        ReaderFloatingButton.SharePage -> Res.string.rover_floating_share_page
        ReaderFloatingButton.DownloadChapter -> Res.string.rover_floating_download_chapter
        ReaderFloatingButton.JumpToPage -> Res.string.rover_floating_jump_to_page
        ReaderFloatingButton.ReaderSettings -> Res.string.rover_floating_reader_settings
    }

/** The word on a floating pill: short enough for a 48 point disc. */
@Composable
private fun floatingWord(
    button: ReaderFloatingButton,
    autoScrolling: Boolean,
): String =
    when (button) {
        ReaderFloatingButton.RotateScreen -> "ROT"
        ReaderFloatingButton.AutoScroll -> if (autoScrolling) stringResource(Res.string.rover_floating_stop).mintCaps() else "AUTO"
        ReaderFloatingButton.SharePage -> "SHARE"
        ReaderFloatingButton.DownloadChapter -> "SAVE"
        ReaderFloatingButton.JumpToPage -> "JUMP"
        ReaderFloatingButton.ReaderSettings -> "SET"
    }

/**
 * The information line along the top edge while the controls are hidden: where the reader is, the clock and the battery, in mono.
 * [transparent] draws the words with a dark shadow and no scrim; otherwise a soft fade from the top sits under them.
 */
@Composable
public fun MintInfoBar(
    place: List<String>,
    time: String?,
    battery: String?,
    split: Boolean,
    transparent: Boolean,
    visible: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val right = listOfNotNull(time, battery)
    AnimatedVisibility(
        visible && (place.isNotEmpty() || right.isNotEmpty()),
        modifier,
        enter = fadeIn(tween(if (animate) 160 else 0)),
        exit = fadeOut(tween(if (animate) 160 else 0)),
    ) {
        val style =
            MintType.label(LocalMintFonts.current).copy(
                color = MintColors.Bone,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                shadow = if (transparent) Shadow(Color.Black, blurRadius = 4f) else null,
                fontFeatureSettings = "tnum",
            )
        val back =
            if (transparent) {
                Modifier
            } else {
                Modifier.background(
                    androidx.compose.ui.graphics.Brush
                        .verticalGradient(listOf(MintColors.Page.copy(alpha = 0.72f), Color.Transparent)),
                )
            }
        Box(
            Modifier
                .testTag(ReaderOverlayTags.INFO_BAR)
                .fillMaxWidth()
                .then(back)
                .padding(top = contentPadding.calculateTopPadding())
                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
        ) {
            if (split && place.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(place.joinToString("   "), Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (right.isNotEmpty()) BasicText(right.joinToString("   "), style = style, maxLines = 1)
                }
            } else {
                BasicText(
                    (place + right).joinToString("   "),
                    Modifier.align(Alignment.Center),
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A novel's foot while the controls are hidden: the chapter and the position, in small mono on the page's own ink. */
@Composable
public fun MintStatusFooter(
    visible: Boolean,
    chapter: String,
    position: String,
    ink: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(tween(if (animate) 180 else 0)), exit = fadeOut(tween(if (animate) 180 else 0))) {
        val style =
            MintType
                .label(
                    LocalMintFonts.current,
                ).copy(color = ink, fontSize = 10.5.sp, letterSpacing = 0.5.sp, fontFeatureSettings = "tnum")
        Row(Modifier.testTag(ReaderOverlayTags.STATUS_FOOTER).fillMaxWidth().padding(horizontal = 22.dp)) {
            BasicText(chapter.mintCaps(), Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(12.dp))
            BasicText(position, style = style, maxLines = 1, softWrap = false)
        }
    }
}

/** True while read aloud has something to control. */
public fun ListenUi.barVisible(): Boolean =
    available && (status == ListenStatus.Buffering || status == ListenStatus.Playing || status == ListenStatus.Paused)

/** The read aloud bar over the dock: where the voice is ("5 / 34"), play or pause, and stop, as Mint words on a dark panel. */
@Composable
public fun MintReadAloudBar(
    listen: ListenUi,
    chromeVisible: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    lift: Boolean = true,
) {
    val fonts = LocalMintFonts.current
    val rise =
        if (!lift) {
            0.dp
        } else if (chromeVisible) {
            168.dp
        } else {
            28.dp
        }
    Row(
        modifier
            .testTag(ReaderOverlayTags.READ_ALOUD)
            .padding(bottom = contentPadding.calculateBottomPadding() + rise, start = 16.dp, end = 16.dp)
            .mintPanel()
            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (listen.status == ListenStatus.Buffering) {
            MintSpinner(size = 14.dp)
            MonoLabel(stringResource(Res.string.rover_listen_preparing), color = MintColors.Bone)
        } else {
            BasicText(
                "${listen.index + 1} / ${listen.count}",
                style = MintType.label(fonts).copy(color = MintColors.Bone, fontFeatureSettings = "tnum"),
            )
        }
        MintTextAction(
            stringResource(if (listen.active) Res.string.rover_listen_pause else Res.string.rover_listen_play),
            { onEvent(ReaderEvent.ToggleReadAloud) },
            tone = MintTone.Accent,
        )
        MintTextAction(stringResource(Res.string.rover_listen_stop), { onEvent(ReaderEvent.StopReadAloud) }, tone = MintTone.Dim)
    }
}

/**
 * A small Mint menu that drops out of the control it was held from, over a clear layer that closes it on a tap outside or Back.
 * [alignment] puts it in a corner of the reader; [padding] keeps it clear of the control.
 */
@Composable
private fun DropPanel(
    alignment: Alignment,
    padding: PaddingValues,
    width: Dp,
    tag: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalBackHandler.current(true, onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(alignment)
                .padding(padding)
                .width(width)
                .testTag(tag)
                .mintPanel()
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .padding(vertical = 6.dp),
            content = content,
        )
    }
}

@Composable
private fun DropRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun RowText(
    text: String,
    chosen: Boolean,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text,
        modifier,
        style =
            MintType
                .body(
                    LocalMintFonts.current,
                ).copy(color = if (chosen) LocalMintAccent.current else MintColors.Bone, fontSize = 14.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The speeds a hold on Auto opens: start or pause, the three named speeds (a tap picks one and closes), and a step slower or faster
 * that keeps the menu open. [fromFloating] sets it beside the floating buttons rather than above the dock.
 */
@Composable
public fun MintAutoPlayMenu(
    menu: AutoPlayMenu,
    bottomClearance: Dp,
    onEvent: (ReaderEvent) -> Unit,
    onDismiss: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
) {
    DropPanel(
        Alignment.BottomEnd,
        PaddingValues(end = 14.dp, bottom = contentPadding.calculateBottomPadding() + bottomClearance),
        200.dp,
        ReaderOverlayTags.AUTOPLAY_MENU,
        onDismiss,
    ) {
        DropRow({ onEvent(ReaderEvent.ToggleAutoScroll) }, enabled = !menu.off) {
            BasicText(
                stringResource(if (menu.playing) Res.string.rover_autoplay_pause else Res.string.rover_autoplay_play).mintCaps(),
                style =
                    MintType
                        .button(
                            LocalMintFonts.current,
                        ).copy(color = LocalMintAccent.current, fontSize = 13.sp, letterSpacing = 1.sp),
            )
        }
        Hairline()
        for (preset in AutoPlayPreset.entries) {
            val chosen = menu.preset == preset
            DropRow({
                onEvent(ReaderEvent.SetAutoPlaySpeed(menu.speedOf(preset)))
                onDismiss()
            }) {
                RowText(stringResource(presetName(preset)), chosen, Modifier.weight(1f))
                if (chosen) Dot()
            }
        }
        Hairline()
        val strip = menu.kind == AutoPlayKind.Strip
        val step = if (strip) menu.step * 2.0 else menu.step
        val current = if (menu.off) menu.speedOf(AutoPlayPreset.Medium) else menu.value
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MintTextAction("−", {
                onEvent(ReaderEvent.SetAutoPlaySpeed(menu.snapped(current + if (strip) -step else step)))
            }, description = stringResource(Res.string.rover_autoplay_slower))
            MonoLabel(
                when {
                    menu.off -> stringResource(Res.string.rover_autoplay_off)
                    strip -> stringResource(Res.string.rover_autoplay_speed, menu.value.toInt())
                    else -> stringResource(Res.string.rover_autoplay_every, menu.value.toInt())
                },
            )
            MintTextAction("+", {
                onEvent(ReaderEvent.SetAutoPlaySpeed(menu.snapped(current + if (strip) step else -step)))
            }, description = stringResource(Res.string.rover_autoplay_faster))
        }
    }
}

private fun presetName(preset: AutoPlayPreset): StringResource =
    when (preset) {
        AutoPlayPreset.Slow -> Res.string.rover_autoplay_slow
        AutoPlayPreset.Medium -> Res.string.rover_autoplay_medium
        AutoPlayPreset.Fast -> Res.string.rover_autoplay_fast
    }

@Composable
private fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(1.dp)
            .background(MintColors.Line),
    )
}

@Composable
private fun Dot() {
    Box(Modifier.size(6.dp).background(LocalMintAccent.current, CircleShape))
}

/**
 * The translation menu a hold on Translate opens: how far the chapter has come, the whole chapter switch, translate every page now,
 * and the likely languages (More opens the rest in place). A language without its pack says so and asks to download it.
 */
@Composable
public fun MintTranslationMenu(
    translation: TranslationUi,
    pageCount: Int,
    onEvent: (ReaderEvent) -> Unit,
    onDismiss: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var all by remember { mutableStateOf(false) }
    val progress = translation.progress
    DropPanel(
        Alignment.TopEnd,
        PaddingValues(end = 14.dp, top = contentPadding.calculateTopPadding() + 62.dp),
        256.dp,
        ReaderOverlayTags.TRANSLATION_MENU,
        onDismiss,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoLabel(
                when {
                    progress.total <= 0 -> stringResource(Res.string.rover_trans_off)
                    progress.finished -> stringResource(Res.string.rover_trans_all_done, progress.total)
                    progress.running -> stringResource(Res.string.rover_trans_working, progress.done, progress.total)
                    else -> stringResource(Res.string.rover_trans_done, progress.done, progress.total)
                },
                maxLines = 2,
            )
            if (progress.total > 0) MintProgressBar(progress.fraction.toFloat(), Modifier.fillMaxWidth())
        }
        DropRow({ onEvent(ReaderEvent.SetChapterTranslation(!translation.chapterOn)) }) {
            RowText(stringResource(Res.string.rover_trans_whole), false, Modifier.weight(1f))
            MonoLabel(
                if (translation.chapterOn) "ON" else "OFF",
                color = if (translation.chapterOn) LocalMintAccent.current else MintColors.Dim,
            )
        }
        if (pageCount > 0 && !progress.finished) {
            DropRow({ onEvent(ReaderEvent.TranslateChapterNow) }) { RowText(stringResource(Res.string.rover_trans_now, pageCount), true) }
        }
        Hairline()
        MonoLabel(stringResource(Res.string.rover_trans_into), Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp))
        if (translation.languages.isEmpty()) {
            Box(Modifier.padding(16.dp)) { MintSpinner() }
        } else {
            val needsPack = stringResource(Res.string.rover_trans_needs_pack)
            val shown = if (all) translation.languages else translation.languages.take(QUICK_LANGUAGES)
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                for (language in shown) {
                    val chosen = language.code == translation.target
                    DropRow(
                        {
                            onEvent(ReaderEvent.SetTranslationTarget(language.code))
                            onDismiss()
                        },
                        Modifier.semantics { if (!language.installed) contentDescription = "${language.label}, $needsPack" },
                    ) {
                        RowText(language.label, chosen, Modifier.weight(1f))
                        when {
                            chosen -> Dot()
                            !language.installed -> MonoLabel("PACK")
                        }
                    }
                }
            }
        }
        if (translation.languages.size > QUICK_LANGUAGES) {
            DropRow({ all = !all }) {
                MonoLabel(stringResource(if (all) Res.string.rover_trans_fewer else Res.string.rover_trans_more))
            }
        }
    }
}

/** "Read in Incognito?" before a Mature or Unrestricted title opens under the Ask rule. Dismissing answers with nothing. */
@Composable
public fun MintIncognitoAsk(
    ask: IncognitoAsk,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    MintDialog(
        stringResource(Res.string.rover_incognito_title),
        { onEvent(ReaderEvent.AnswerIncognitoAsk(null)) },
        Modifier.testTag(ReaderOverlayTags.INCOGNITO),
        message = stringResource(Res.string.rover_incognito_body, ask.safetyLabel),
        animate = animate,
        content = {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (
                (choice, label) in
                listOf(
                    IncognitoChoice.ReadIncognito to Res.string.rover_incognito_read,
                    IncognitoChoice.NotThisTime to Res.string.rover_incognito_not_now,
                    IncognitoChoice.Always to Res.string.rover_incognito_always,
                    IncognitoChoice.Never to Res.string.rover_incognito_never,
                )
                ) {
                    MintTextAction(
                        stringResource(label),
                        { onEvent(ReaderEvent.AnswerIncognitoAsk(choice)) },
                        Modifier.testTag(ReaderOverlayTags.incognito(choice)),
                        tone = if (choice == IncognitoChoice.ReadIncognito) MintTone.Accent else MintTone.Bone,
                    )
                }
            }
        },
        actions = {},
    )
}

/** "Download language packs?", then a wait while they download. Closing the question is saying no. */
@Composable
public fun MintTranslationPrompt(
    prompt: TranslationPrompt,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    when (prompt) {
        is TranslationPrompt.Download -> {
            val names =
                if (prompt.names.size == 2) {
                    stringResource(Res.string.rover_pack_and, prompt.names[0], prompt.names[1])
                } else {
                    prompt.names.joinToString(", ")
                }
            MintDialog(
                stringResource(Res.string.rover_pack_title),
                { onEvent(ReaderEvent.AnswerPackPrompt(download = false)) },
                Modifier.testTag(ReaderOverlayTags.PACK_PROMPT),
                message = stringResource(Res.string.rover_pack_body, prompt.noun, names),
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.rover_pack_cancel),
                    { onEvent(ReaderEvent.AnswerPackPrompt(download = false)) },
                    Modifier.testTag(ReaderOverlayTags.PACK_CANCEL),
                    tone = MintTone.Dim,
                )
                MintTextAction(
                    stringResource(Res.string.rover_pack_download),
                    { onEvent(ReaderEvent.AnswerPackPrompt(download = true)) },
                    Modifier.testTag(ReaderOverlayTags.PACK_DOWNLOAD),
                    tone = MintTone.Accent,
                )
            }
        }

        is TranslationPrompt.Downloading -> {
            MintDialog(prompt.text, {}, Modifier.testTag(ReaderOverlayTags.PACK_PROGRESS), animate = animate, content = {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 22.dp) }
            }, actions = {})
        }
    }
}

private const val HIDDEN_ALPHA = 0.5f
private val FLOATING_SIZE = 46.dp
private const val QUICK_LANGUAGES = 4
private const val ARRIVAL_BAR_DELAY_MS = 260L
private const val ARRIVAL_BAR_MS = 700
private const val ARRIVAL_SHOWN_MS = 2600L
private const val ARRIVAL_EXIT_MS = 260
