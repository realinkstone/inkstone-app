package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.FrameAccess
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookIssue
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.TagStyle
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.GuildLookEditorEvent
import moe.boundless.feature.social.guilds.GuildLookEditorUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_access_earned
import moe.boundless.ui.app.resources.cg_access_supporter
import moe.boundless.ui.app.resources.cg_frame_aurora
import moe.boundless.ui.app.resources.cg_frame_bronze
import moe.boundless.ui.app.resources.cg_frame_duo
import moe.boundless.ui.app.resources.cg_frame_edge
import moe.boundless.ui.app.resources.cg_frame_gold
import moe.boundless.ui.app.resources.cg_frame_plain
import moe.boundless.ui.app.resources.cg_frame_sheen
import moe.boundless.ui.app.resources.cg_frame_silver
import moe.boundless.ui.app.resources.cg_look_colour_one
import moe.boundless.ui.app.resources.cg_look_colour_two
import moe.boundless.ui.app.resources.cg_look_colours
import moe.boundless.ui.app.resources.cg_look_contrast_low
import moe.boundless.ui.app.resources.cg_look_contrast_ok
import moe.boundless.ui.app.resources.cg_look_frame
import moe.boundless.ui.app.resources.cg_look_hex
import moe.boundless.ui.app.resources.cg_look_issue_colour
import moe.boundless.ui.app.resources.cg_look_issue_contrast
import moe.boundless.ui.app.resources.cg_look_issue_frame_earned
import moe.boundless.ui.app.resources.cg_look_issue_frame_locked
import moe.boundless.ui.app.resources.cg_look_issue_pattern_locked
import moe.boundless.ui.app.resources.cg_look_issue_tag_locked
import moe.boundless.ui.app.resources.cg_look_pattern
import moe.boundless.ui.app.resources.cg_look_preview
import moe.boundless.ui.app.resources.cg_look_readonly
import moe.boundless.ui.app.resources.cg_look_tag
import moe.boundless.ui.app.resources.cg_look_title
import moe.boundless.ui.app.resources.cg_pattern_dots
import moe.boundless.ui.app.resources.cg_pattern_lines
import moe.boundless.ui.app.resources.cg_pattern_waves
import moe.boundless.ui.app.resources.cg_revert
import moe.boundless.ui.app.resources.cg_save
import moe.boundless.ui.app.resources.cg_saved
import moe.boundless.ui.app.resources.cg_swatch
import moe.boundless.ui.app.resources.cg_tag_outline
import moe.boundless.ui.app.resources.cg_tag_plain
import moe.boundless.ui.app.resources.cg_tag_solid
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.stringResource

private const val HEX_LENGTH = 7
private const val FRAME_COLUMNS = 3

/**
 * The look editor in Mint: pattern, two colours, tag style and frame, with the card drawn live. A choice the guild cannot use yet
 * can be tried and says why, and Save stays off until the look is allowed and readable.
 */
@Composable
public fun GuildLookScreen(
    slug: String,
    state: GuildLookEditorUiState,
    onEvent: (GuildLookEditorEvent) -> Unit,
    nav: GuildNav,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val error = state.error?.let { communityErrorText(it) }
    val notice = error ?: if (state.justSaved) stringResource(Res.string.cg_saved) else null
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_look_title), nav.back, Modifier, contentPadding, animate) {
            val draft = state.draft
            when {
                state.phase == SocialPhase.Loading -> {
                    GuildLoading()
                }

                state.phase == SocialPhase.Failed || draft == null -> {
                    CommunityFailure(state.error, { onEvent(GuildLookEditorEvent.Refresh) })
                }

                else -> {
                    Preview(draft, slug.mintCaps(), animate)
                    PatternSection(state, draft, onEvent)
                    ColourSection(state, draft, onEvent)
                    TagSection(state, draft, onEvent)
                    FrameSection(state, draft, onEvent)
                    if (state.issues.isNotEmpty()) {
                        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.issues.forEach { MintBody(lookIssueText(it), color = MintColors.ErrorInk) }
                        }
                    }
                    if (state.canEdit) {
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            MintTextAction(
                                stringResource(Res.string.cg_revert),
                                { onEvent(GuildLookEditorEvent.Revert) },
                                enabled =
                                    draft != state.current,
                            )
                            MintTextAction(
                                stringResource(Res.string.cg_save),
                                { onEvent(GuildLookEditorEvent.Save) },
                                Modifier.testTag(GuildTags.SAVE),
                                tone = MintTone.Accent,
                                enabled = state.canSave,
                            )
                        }
                    } else {
                        MintBody(stringResource(Res.string.cg_look_readonly), Modifier.padding(top = 12.dp), color = MintColors.Dim)
                    }
                }
            }
        }
        GuildToast(
            notice,
            { onEvent(GuildLookEditorEvent.DismissError) },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError =
                error != null,
        )
    }
}

@Composable
private fun Preview(
    look: Look,
    tag: String,
    animate: Boolean,
) {
    val shape = RoundedCornerShape(4.dp)
    ProfileCardFrame(look, Modifier.fillMaxWidth().padding(top = 8.dp), shape, animated = animate) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MintColors.Surface)
                .border(MintMetrics.Hairline, MintColors.Line, shape),
        ) {
            GuildBanner(look, tag)
            MintBody(stringResource(Res.string.cg_look_preview), Modifier.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 16.dp))
        }
    }
}

@Composable
private fun PatternSection(
    state: GuildLookEditorUiState,
    draft: Look,
    onEvent: (GuildLookEditorEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cg_look_pattern))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.patterns.forEach { choice ->
            val chosen = draft.pattern == choice.pattern
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BannerSwatch(
                    draft.copy(pattern = choice.pattern),
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .then(if (chosen) Modifier.border(2.dp, MintColors.Bone, RoundedCornerShape(4.dp)) else Modifier)
                        .clickable(role = Role.RadioButton) { onEvent(GuildLookEditorEvent.SetPattern(choice.pattern)) },
                )
                MonoLabel(
                    stringResource(patternRes(choice.pattern)) + accessSuffix(choice.access),
                    Modifier.fillMaxWidth(),
                    color = if (chosen) MintColors.Bone else MintColors.Dim,
                )
            }
        }
    }
}

private fun patternRes(pattern: LookPattern) =
    when (pattern) {
        LookPattern.Lines -> Res.string.cg_pattern_lines
        LookPattern.Dots -> Res.string.cg_pattern_dots
        LookPattern.Waves -> Res.string.cg_pattern_waves
    }

@Composable
private fun accessSuffix(access: FrameAccess): String =
    when (access) {
        FrameAccess.Free -> ""
        FrameAccess.Locked -> " (" + stringResource(Res.string.cg_access_supporter) + ")"
        FrameAccess.Earned -> " (" + stringResource(Res.string.cg_access_earned) + ")"
    }

@Composable
private fun ColourSection(
    state: GuildLookEditorUiState,
    draft: Look,
    onEvent: (GuildLookEditorEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cg_look_colours))
    ColourRow(
        stringResource(Res.string.cg_look_colour_one),
        draft.c0,
        state.issues.any { it is LookIssue.BadColour && it.field == "c0" },
    ) { onEvent(GuildLookEditorEvent.SetC0(it)) }
    ColourRow(
        stringResource(Res.string.cg_look_colour_two),
        draft.c1,
        state.issues.any { it is LookIssue.BadColour && it.field == "c1" },
    ) { onEvent(GuildLookEditorEvent.SetC1(it)) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColourRow(
    label: String,
    value: String,
    bad: Boolean,
    onPick: (String) -> Unit,
) {
    val colours = GuildRules.LookColours
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(label, style = MintType.title(LocalMintFonts.current))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            colours.forEachIndexed { i, hex ->
                Dot(hex, value.equals(hex, ignoreCase = true), stringResource(Res.string.cg_swatch, i + 1, colours.size)) { onPick(hex) }
            }
        }
        MintTextField(value, { onPick(it.take(HEX_LENGTH)) }, label = stringResource(Res.string.cg_look_hex), isError = bad)
    }
}

/** One round colour dot of a picker: a ring when it is the one chosen, a name for a screen reader. */
@Composable
internal fun GuildColourDot(
    color: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(44.dp).clickable(role = Role.RadioButton, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(color)
                .then(if (selected) Modifier.border(2.dp, MintColors.Bone, CircleShape) else Modifier),
        )
    }
}

@Composable
private fun Dot(
    hex: String,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) = GuildColourDot(CommunityPalette.hex(hex, Color.Gray), selected, label, onClick)

@Composable
private fun TagSection(
    state: GuildLookEditorUiState,
    draft: Look,
    onEvent: (GuildLookEditorEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cg_look_tag))
    val labels = state.tagStyles.associate { it.style to stringResource(tagStyleRes(it.style)) + accessSuffix(it.access) }
    MintChoices(
        state.tagStyles.map { it.style },
        draft.tagStyle,
        { labels.getValue(it) },
        { onEvent(GuildLookEditorEvent.SetTagStyle(it)) },
    )
    state.contrast?.let { report ->
        MintBody(
            stringResource(if (report.passes) Res.string.cg_look_contrast_ok else Res.string.cg_look_contrast_low),
            Modifier.padding(top = 8.dp),
            color = if (report.passes) CommunityPalette.Ok else MintColors.ErrorInk,
        )
    }
}

private fun tagStyleRes(style: TagStyle) =
    when (style) {
        TagStyle.Plain -> Res.string.cg_tag_plain
        TagStyle.Outline -> Res.string.cg_tag_outline
        TagStyle.Solid -> Res.string.cg_tag_solid
    }

@Composable
private fun FrameSection(
    state: GuildLookEditorUiState,
    draft: Look,
    onEvent: (GuildLookEditorEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cg_look_frame))
    state.frames.chunked(FRAME_COLUMNS).forEach { rowChoices ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rowChoices.forEach { choice ->
                FrameTile(choice.frame, choice.access, draft, draft.frame == choice.frame, Modifier.weight(1f)) {
                    onEvent(GuildLookEditorEvent.SetFrame(choice.frame))
                }
            }
            repeat(FRAME_COLUMNS - rowChoices.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun FrameTile(
    frame: LookFrame,
    access: FrameAccess,
    look: Look,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .then(if (selected) Modifier.border(2.dp, LocalMintAccent.current, shape) else Modifier)
            .padding(4.dp)
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        ProfileCardFrame(look.copy(frame = frame), Modifier.fillMaxSize(), shape, animated = false) {
            Box(Modifier.fillMaxSize().clip(shape).background(MintColors.Surface), contentAlignment = Alignment.Center) {
                BasicText(
                    stringResource(frameRes(frame)),
                    style =
                        MintType
                            .label(
                                LocalMintFonts.current,
                            ).copy(color = MintColors.Bone, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                )
                if (access != FrameAccess.Free) {
                    MonoLabel(
                        stringResource(if (access == FrameAccess.Locked) Res.string.cg_access_supporter else Res.string.cg_access_earned),
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    )
                }
            }
        }
    }
}

private fun frameRes(frame: LookFrame) =
    when (frame) {
        LookFrame.Plain -> Res.string.cg_frame_plain
        LookFrame.Edge -> Res.string.cg_frame_edge
        LookFrame.Duo -> Res.string.cg_frame_duo
        LookFrame.Aurora -> Res.string.cg_frame_aurora
        LookFrame.Sheen -> Res.string.cg_frame_sheen
        LookFrame.Gold -> Res.string.cg_frame_gold
        LookFrame.Silver -> Res.string.cg_frame_silver
        LookFrame.Bronze -> Res.string.cg_frame_bronze
    }

@Composable
private fun lookIssueText(issue: LookIssue): String =
    when (issue) {
        is LookIssue.FrameLocked -> stringResource(Res.string.cg_look_issue_frame_locked)
        is LookIssue.FrameEarned -> stringResource(Res.string.cg_look_issue_frame_earned)
        is LookIssue.PatternLocked -> stringResource(Res.string.cg_look_issue_pattern_locked)
        is LookIssue.TagStyleLocked -> stringResource(Res.string.cg_look_issue_tag_locked)
        is LookIssue.BadColour -> stringResource(Res.string.cg_look_issue_colour, if (issue.field == "c0") 1 else 2)
        is LookIssue.LowContrast -> stringResource(Res.string.cg_look_issue_contrast, if (issue.field == "c0") 1 else 2)
    }
