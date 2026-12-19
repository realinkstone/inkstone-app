package moe.boundless.ui.app.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.onboarding_accent_body
import moe.boundless.ui.app.resources.onboarding_accent_eyebrow
import moe.boundless.ui.app.resources.onboarding_accent_title
import moe.boundless.ui.app.resources.onboarding_continue
import moe.boundless.ui.app.resources.onboarding_finish_body
import moe.boundless.ui.app.resources.onboarding_finish_eyebrow
import moe.boundless.ui.app.resources.onboarding_finish_title
import moe.boundless.ui.app.resources.onboarding_icon_body
import moe.boundless.ui.app.resources.onboarding_icon_eyebrow
import moe.boundless.ui.app.resources.onboarding_icon_title
import moe.boundless.ui.app.resources.onboarding_sidebar_body
import moe.boundless.ui.app.resources.onboarding_sidebar_eyebrow
import moe.boundless.ui.app.resources.onboarding_sidebar_title
import moe.boundless.ui.app.resources.onboarding_skip
import moe.boundless.ui.app.resources.onboarding_start
import moe.boundless.ui.app.resources.onboarding_step_of
import moe.boundless.ui.app.resources.onboarding_welcome_body
import moe.boundless.ui.app.resources.onboarding_welcome_eyebrow
import moe.boundless.ui.app.resources.onboarding_welcome_product
import moe.boundless.ui.app.resources.onboarding_welcome_title
import moe.boundless.ui.app.settings.AccentSwatches
import moe.boundless.ui.app.settings.AppIcons
import moe.boundless.ui.app.settings.navigation.NavigationChoice
import moe.boundless.ui.app.settings.storedAccentId
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintAccents
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLaunchMark
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What only the platform can offer on the introduction: the app icon in use (null where it cannot change) and the sidebar looks
 * (none where there is no sidebar to dress). The choices report back through [onAppIcon] and [onSidebarLook].
 */
public class OnboardingPlatform(
    public val appIcon: String? = null,
    public val onAppIcon: (String) -> Unit = {},
    public val sidebarLooks: List<NavigationChoice> = emptyList(),
    public val sidebarLook: String = "",
    public val onSidebarLook: (String) -> Unit = {},
)

/**
 * The first run introduction in Mint: a welcome, the accent, the app icon and the sidebar where the platform has them, and a last
 * page. Every choice is the Appearance setting, stored the moment it is made, so the page restyles live and Skip loses nothing.
 */
@Composable
public fun OnboardingScreen(
    state: AppearanceUiState,
    onEvent: (AppearanceEvent) -> Unit,
    onFinish: () -> Unit,
    platform: OnboardingPlatform,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val direction = LocalLayoutDirection.current
    val offersIcons = platform.appIcon != null
    val offersSidebar = platform.sidebarLooks.isNotEmpty()
    val steps = remember(offersIcons, offersSidebar) { OnboardingRules.steps(offersIcons, offersSidebar) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val at = index.coerceIn(0, steps.lastIndex)
    val step = steps[at]
    val last = OnboardingRules.next(at, steps.size) == null
    val advance = {
        val next = OnboardingRules.next(at, steps.size)
        if (next == null) onFinish() else index = next
    }
    var sidebarLook by remember { mutableStateOf(platform.sidebarLook) }
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(OnboardingTags.ROOT), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = OnboardingRules.MAX_WIDTH_DP.dp)
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            Header(at, steps.size, OnboardingRules.skipOffered(at, steps.size), onFinish)
            val pages = @Composable { page: OnboardingStep ->
                Page(page, state, onEvent, platform, sidebarLook, { sidebarLook = it }, animate)
            }
            if (animate) {
                AnimatedContent(
                    targetState = step,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val shift = { width: Int -> if (forward) width / 6 else -width / 6 }
                        (
                            fadeIn(tween(420, easing = MintMotion.Ease)) +
                                slideInHorizontally(tween(520, easing = MintMotion.Ease)) { shift(it) }
                        ) togetherWith
                            (fadeOut(tween(200)) + slideOutHorizontally(tween(320, easing = MintMotion.Ease)) { -shift(it) })
                    },
                    label = "onboardingPage",
                ) { page -> pages(page) }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) { pages(step) }
            }
            MintButton(
                stringResource(if (last) Res.string.onboarding_start else Res.string.onboarding_continue),
                advance,
                Modifier
                    .padding(
                        start = MintMetrics.Gutter,
                        end = MintMetrics.Gutter,
                        top = 12.dp,
                        bottom =
                            contentPadding.calculateBottomPadding() + 20.dp,
                    ).testTag(OnboardingTags.CONTINUE),
            )
        }
    }
}

// The counter and Skip over a rule cut in one segment for each page, the pages up to this one in the accent.
@Composable
private fun Header(
    index: Int,
    count: Int,
    skip: Boolean,
    onSkip: () -> Unit,
) {
    val description = stringResource(Res.string.onboarding_step_of, index + 1, count)
    Column(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter)) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(
                OnboardingRules.counter(index, count),
                Modifier.weight(1f).semantics { contentDescription = description },
                MintColors.Bone,
            )
            if (skip) {
                MintTextAction(
                    stringResource(Res.string.onboarding_skip),
                    onSkip,
                    Modifier.testTag(OnboardingTags.SKIP),
                    tone = MintTone.Dim,
                )
            }
        }
        Row(Modifier.fillMaxWidth().testTag(OnboardingTags.PROGRESS), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val accent = LocalMintAccent.current
            repeat(count) { position ->
                val color by animateColorAsState(if (position <= index) accent else MintColors.Line, tween(400, easing = MintMotion.Ease))
                Box(Modifier.weight(1f).height(2.dp).background(color))
            }
        }
    }
}

private class Words(
    val eyebrow: StringResource,
    val title: StringResource,
    val body: StringResource,
)

private fun wordsOf(step: OnboardingStep): Words =
    when (step) {
        OnboardingStep.Welcome -> {
            Words(
                Res.string.onboarding_welcome_eyebrow,
                Res.string.onboarding_welcome_title,
                Res.string.onboarding_welcome_body,
            )
        }

        OnboardingStep.Accent -> {
            Words(
                Res.string.onboarding_accent_eyebrow,
                Res.string.onboarding_accent_title,
                Res.string.onboarding_accent_body,
            )
        }

        OnboardingStep.Icon -> {
            Words(Res.string.onboarding_icon_eyebrow, Res.string.onboarding_icon_title, Res.string.onboarding_icon_body)
        }

        OnboardingStep.Sidebar -> {
            Words(
                Res.string.onboarding_sidebar_eyebrow,
                Res.string.onboarding_sidebar_title,
                Res.string.onboarding_sidebar_body,
            )
        }

        OnboardingStep.Finish -> {
            Words(
                Res.string.onboarding_finish_eyebrow,
                Res.string.onboarding_finish_title,
                Res.string.onboarding_finish_body,
            )
        }
    }

@Composable
private fun Page(
    step: OnboardingStep,
    state: AppearanceUiState,
    onEvent: (AppearanceEvent) -> Unit,
    platform: OnboardingPlatform,
    sidebarLook: String,
    onSidebarLook: (String) -> Unit,
    animate: Boolean,
) {
    val words = wordsOf(step)
    val entrances = rememberEntrances()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(OnboardingTags.page(step)),
    ) {
        Spacer(Modifier.height(if (step == OnboardingStep.Welcome) 36.dp else 20.dp))
        if (step == OnboardingStep.Welcome) {
            MintLaunchMark(Modifier.size(132.dp, 111.dp).fadeUp(entrances, "mark", 0, animate))
            Spacer(Modifier.height(36.dp))
        }
        MonoLabel(stringResource(words.eyebrow), Modifier.fadeUp(entrances, "eyebrow", 1, animate), LocalMintAccent.current)
        FittedHeadline(stringResource(words.title), Modifier.fillMaxWidth().padding(top = 12.dp), largest = 104.sp, animate = animate)
        if (step == OnboardingStep.Welcome) {
            MonoLabel(
                stringResource(Res.string.onboarding_welcome_product),
                Modifier.padding(top = 10.dp).fadeUp(entrances, "product", 2, animate),
            )
        }
        MintBody(stringResource(words.body), Modifier.padding(top = 20.dp).fadeUp(entrances, "body", 3, animate))
        Spacer(Modifier.height(28.dp))
        Column(Modifier.fadeUp(entrances, "choices", 4, animate)) {
            when (step) {
                OnboardingStep.Accent -> {
                    AccentSwatches(MintAccents.byId(state.settings.accentId).id) { onEvent(AppearanceEvent.SetAccent(storedAccentId(it))) }
                }

                OnboardingStep.Icon -> {
                    val icon = platform.appIcon
                    if (icon != null) {
                        var chosen by remember(icon) { mutableStateOf(icon) }
                        AppIcons(chosen) {
                            chosen = it
                            platform.onAppIcon(it)
                        }
                    }
                }

                OnboardingStep.Sidebar -> {
                    for (option in platform.sidebarLooks) {
                        MintOptionRow(
                            option.title,
                            option.id == sidebarLook,
                            {
                                onSidebarLook(option.id)
                                platform.onSidebarLook(option.id)
                            },
                            Modifier.testTag(OnboardingTags.sidebar(option.id)),
                            note = option.note,
                        )
                    }
                }

                OnboardingStep.Welcome, OnboardingStep.Finish -> {}
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
