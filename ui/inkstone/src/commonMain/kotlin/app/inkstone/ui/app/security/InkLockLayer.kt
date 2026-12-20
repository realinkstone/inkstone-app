package app.inkstone.ui.app.security

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMark
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.InkTheme
import app.inkstone.ui.ink.inkPressScale
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.security.PinLockout
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState

/** Test tags of the lock screen. The pad keys are `pin_key_0` to `pin_key_9` and `pin_backspace`. */
public object InkLockTags {
    public const val SCREEN: String = "lock_screen"
    public const val WAIT: String = "lock_wait"
    public const val COVER: String = "lock_cover"
    public const val HEADLINE: String = "lock_headline"
    public const val MESSAGE: String = "lock_message"
    public const val BIOMETRIC: String = "lock_biometric"
    public const val FORGOT: String = "lock_forgot"
    public const val SET_NEW_PIN: String = "lock_set_new_pin"
    public const val RESET: String = "lock_reset"
    public const val CANCEL_RESET: String = "lock_cancel_reset"
    public const val CONFIRM_RESET: String = "lock_confirm_reset"
    public const val DOTS: String = "pin_dots"
    public const val BACKSPACE: String = "pin_backspace"

    public fun key(digit: Int): String = "pin_key_$digit"
}

/** The light or dark the lock draws in, and whether dark is true black. */
public data class InkShade(
    val dark: Boolean,
    val black: Boolean = false,
)

/**
 * The shade InkstoneApp draws in, so the lock matches the app under it: the saved appearance in [preferences], with System
 * following [systemDark]. Until the settings are read it follows [systemDark].
 */
@Composable
public fun rememberInkShade(
    preferences: AppearancePreferences,
    systemDark: Boolean,
): InkShade {
    val mode by remember(preferences) { preferences.settings.map { it.mode } }.collectAsState(null)
    return when (mode) {
        null, AppearanceMode.System -> InkShade(systemDark)
        AppearanceMode.Light -> InkShade(dark = false)
        AppearanceMode.Amoled -> InkShade(dark = true, black = true)
        AppearanceMode.Dark -> InkShade(dark = true)
    }
}

/**
 * What App Lock draws over the app, in Inkstone's ink: while [LockUiState.blocksApp] the lock screen (only the mark until the
 * settings are read, so a locked app never shows a frame of itself) and, when Hide in App Switcher is on and the app is not in
 * front, the plain cover. It takes every touch. The state and events are the App Lock gate's; [dark] and [black] are the app's.
 */
@Composable
public fun InkLockLayer(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
    dark: Boolean,
    modifier: Modifier = Modifier,
    black: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    InkTheme(dark, black) {
        Box(modifier.fillMaxSize()) {
            if (state.blocksApp) {
                if (state.resolved) {
                    LockScreen(state, onEvent, contentPadding, animate)
                } else {
                    MarkPage(Modifier.testTag(InkLockTags.WAIT))
                }
            }
            if (state.coverShown) MarkPage(Modifier.testTag(InkLockTags.COVER))
        }
    }
}

/** The plain cover on its own: the page with the mark in the middle, taking every touch. */
@Composable
public fun InkLockCover(
    dark: Boolean,
    modifier: Modifier = Modifier,
    black: Boolean = false,
) {
    InkTheme(dark, black) { MarkPage(modifier.testTag(InkLockTags.COVER)) }
}

@Composable
private fun MarkPage(modifier: Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Ink.colors.paper)
            .pointerInput(Unit) {},
        contentAlignment = Alignment.Center,
    ) {
        InkMark(size = 52.dp)
    }
}

private val COLUMN_MAX = 400.dp

@Composable
private fun LockScreen(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
    contentPadding: PaddingValues,
    animate: Boolean,
) {
    val direction = LocalLayoutDirection.current
    val appear = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(InkMotion.LONG, easing = InkMotion.Enter)) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Ink.colors.paper)
            .pointerInput(Unit) {}
            .testTag(InkLockTags.SCREEN),
    ) {
        val tall = maxHeight
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = tall)
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                    bottom = contentPadding.calculateBottomPadding(),
                ).padding(horizontal = InkSpace.Gutter, vertical = 28.dp)
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * 16.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = COLUMN_MAX).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                InkMark(size = 44.dp)
                Spacer(Modifier.height(22.dp))
                if (animate) {
                    Crossfade(state.phase, animationSpec = tween(InkMotion.MEDIUM, easing = InkMotion.Standard), label = "phase") {
                        Head(it, state)
                    }
                } else {
                    Head(state.phase, state)
                }
                Body(state, onEvent, animate)
            }
        }
    }
}

private class Words(
    val lead: String,
    val seal: String,
    val note: String,
)

private fun words(
    phase: LockPhase,
    state: LockUiState,
): Words =
    when (phase) {
        LockPhase.Pin -> {
            val biometric = state.useBiometric && state.biometricAvailable
            Words("Inkstone is", "locked.", if (biometric) "Enter your PIN, or use ${state.biometricName}." else "Enter your PIN.")
        }

        LockPhase.ChoosingNewPin -> {
            Words("Choose a", "new PIN.", "Four digits you will remember.")
        }

        LockPhase.ChoosingNewPinAgain -> {
            Words("Once more,", "to be sure.", "Enter the new PIN again.")
        }

        LockPhase.NeedsNewPin -> {
            Words(
                "Set a",
                "new PIN.",
                "Your PIN did not carry over from the earlier version. Confirm it is you with this device, then choose a new one.",
            )
        }

        LockPhase.NoRecord -> {
            Words(
                "No PIN",
                "to check.",
                "The saved PIN is missing from this device, so it cannot open Inkstone. Reset App Lock to turn it off.",
            )
        }

        LockPhase.ConfirmingReset -> {
            Words("Turn App Lock", "off?", "Resetting turns App Lock off. You can set a new PIN in Settings.")
        }
    }

@Composable
private fun Head(
    phase: LockPhase,
    state: LockUiState,
) {
    val w = words(phase, state)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        InkKicker("App lock")
        Spacer(Modifier.height(10.dp))
        Box(Modifier.testTag(InkLockTags.HEADLINE)) { InkHeadline(w.lead, w.seal, size = 38) }
        Spacer(Modifier.height(10.dp))
        BasicText(w.note, Modifier.fillMaxWidth(), style = InkText.body().copy(textAlign = TextAlign.Center))
    }
}

@Composable
private fun Body(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
    animate: Boolean,
) {
    val biometric = state.useBiometric && state.biometricAvailable
    when (state.phase) {
        LockPhase.Pin, LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain -> {
            val choosing = state.phase != LockPhase.Pin
            Spacer(Modifier.height(30.dp))
            Dots(state, animate)
            Message(state.message)
            Pad(
                enabled = !state.keypadLocked,
                biometric = if (biometric && !choosing) state else null,
                onEvent = onEvent,
            )
            if (!choosing) {
                Spacer(Modifier.height(18.dp))
                InkButton(
                    "Forgot PIN?",
                    { onEvent(LockEvent.ForgotPin) },
                    Modifier.testTag(InkLockTags.FORGOT),
                    kind = InkButtonKind.Quiet,
                    enabled = !state.authInFlight,
                )
            }
        }

        LockPhase.NeedsNewPin -> {
            Message(state.message)
            InkButton(
                "Set new PIN",
                { onEvent(LockEvent.ForgotPin) },
                Modifier.testTag(InkLockTags.SET_NEW_PIN),
                enabled = !state.authInFlight,
            )
            if (biometric) BiometricButton(state, onEvent)
        }

        LockPhase.NoRecord -> {
            Message(state.message)
            InkButton("Reset App Lock", { onEvent(LockEvent.AskReset) }, Modifier.testTag(InkLockTags.RESET))
            if (biometric) BiometricButton(state, onEvent)
        }

        LockPhase.ConfirmingReset -> {
            Message(state.message)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton(
                    "Cancel",
                    { onEvent(LockEvent.CancelReset) },
                    Modifier.testTag(InkLockTags.CANCEL_RESET),
                    kind = InkButtonKind.Ghost,
                )
                InkButton(
                    "Reset",
                    { onEvent(LockEvent.ConfirmReset) },
                    Modifier.testTag(InkLockTags.CONFIRM_RESET),
                    enabled = !state.authInFlight,
                )
            }
        }
    }
}

@Composable
private fun BiometricButton(
    state: LockUiState,
    onEvent: (LockEvent) -> Unit,
) {
    Spacer(Modifier.height(10.dp))
    InkButton(
        "Use ${state.biometricName}",
        { onEvent(LockEvent.RetryBiometric) },
        Modifier.testTag(InkLockTags.BIOMETRIC),
        kind = InkButtonKind.Ghost,
        icon = biometricIcon(state.biometricName),
        enabled = !state.authInFlight,
    )
}

// The wrong PIN, mismatch, save failure or lockout notice. Its line keeps its height when empty, so the pad never jumps.
@Composable
private fun Message(message: String?) {
    BasicText(
        message.orEmpty(),
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp)
            .heightIn(min = 40.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(InkLockTags.MESSAGE),
        style = InkText.small().copy(color = Ink.colors.danger, textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 20.sp),
    )
}

// Four ink dots that fill as digits are typed. A new error shakes them, as a head shakes no.
@Composable
private fun Dots(
    state: LockUiState,
    animate: Boolean,
) {
    val shake = remember { Animatable(0f) }
    val seen = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(state.message) {
        val fresh = seen[0] == null && state.message != null
        seen[0] = state.message
        if (!animate || !fresh) return@LaunchedEffect
        repeat(SHAKES) {
            shake.animateTo(SHAKE_DP, tween(SHAKE_STEP))
            shake.animateTo(-SHAKE_DP, tween(SHAKE_STEP))
        }
        shake.animateTo(0f, tween(SHAKE_STEP))
    }
    val label = "${state.dots} of ${PinLockout.PIN_LENGTH}"
    Row(
        Modifier
            .graphicsLayer { translationX = shake.value.dp.toPx() }
            .semantics { contentDescription = label }
            .testTag(InkLockTags.DOTS),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val c = Ink.colors
        repeat(PinLockout.PIN_LENGTH) { index ->
            val filled = index < state.dots
            val fill by animateColorAsState(
                if (filled) c.ink else Color.Transparent,
                InkMotion.standard(if (animate) InkMotion.SHORT else 0),
                label = "dot",
            )
            val grow by animateFloatAsState(if (filled) 1f else 0.86f, if (animate) InkMotion.press() else tween(0), label = "dotSize")
            Box(
                Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        scaleX = grow
                        scaleY = grow
                    }.clip(CircleShape)
                    .background(fill)
                    .border(1.4.dp, if (filled) c.ink else c.muted, CircleShape),
            )
        }
    }
}

// Three rows of digits, then the biometric key (or a gap), zero and delete. A locked out pad fades and does not answer.
@Composable
private fun Pad(
    enabled: Boolean,
    biometric: LockUiState?,
    onEvent: (LockEvent) -> Unit,
) {
    // The biometric key stays awake through a lockout: the device can still prove it is the owner.
    val fade by animateFloatAsState(if (enabled) 1f else 0.35f, InkMotion.standard(), label = "pad")
    val faded = Modifier.graphicsLayer { alpha = fade }
    Column(verticalArrangement = Arrangement.spacedBy(KEY_GAP_V)) {
        for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
            Row(faded, horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)) {
                for (digit in row) DigitKey(digit, enabled) { onEvent(LockEvent.Digit(digit)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)) {
            if (biometric != null) {
                IconKey(
                    biometricIcon(biometric.biometricName),
                    "Use ${biometric.biometricName}",
                    enabled = !biometric.authInFlight,
                    tag = InkLockTags.BIOMETRIC,
                    tint = Ink.colors.seal,
                ) { onEvent(LockEvent.RetryBiometric) }
            } else {
                Spacer(Modifier.size(KEY))
            }
            Row(faded, horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)) {
                DigitKey(0, enabled) { onEvent(LockEvent.Digit(0)) }
                IconKey(Backspace, "Delete", enabled, InkLockTags.BACKSPACE, Ink.colors.ink) { onEvent(LockEvent.Backspace) }
            }
        }
    }
}

@Composable
private fun DigitKey(
    digit: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animateColorAsState(if (pressed) c.tileHover else c.tile, InkMotion.standard(InkMotion.SHORT), label = "key")
    Box(
        Modifier
            .inkPressScale(source, 0.92f)
            .size(KEY)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(InkLockTags.key(digit)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(digit.toString(), style = InkText.figure(32).copy(textAlign = TextAlign.Center))
    }
}

@Composable
private fun IconKey(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    tag: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .inkPressScale(source, 0.9f)
            .size(KEY)
            .clip(CircleShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        InkIcon(icon, tint = tint.copy(alpha = if (enabled) 1f else 0.4f), size = 28.dp)
    }
}

private fun biometricIcon(name: String): ImageVector = if (name.contains("face", ignoreCase = true)) Face else Fingerprint

private val KEY = 72.dp
private val KEY_GAP_H = 20.dp
private val KEY_GAP_V = 14.dp
private const val SHAKES = 2
private const val SHAKE_DP = 9f
private const val SHAKE_STEP = 45

// Line icons on Ink's 24 grid with its 1.6 stroke, for the three the lock needs that Ink does not draw.
private fun lineIcon(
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

private val Backspace: ImageVector =
    lineIcon("backspace") {
        moveTo(8.5f, 5.5f)
        lineTo(20f, 5.5f)
        lineTo(20f, 18.5f)
        lineTo(8.5f, 18.5f)
        lineTo(2.8f, 12f)
        close()
        moveTo(11.5f, 9.5f)
        lineTo(16.5f, 14.5f)
        moveTo(16.5f, 9.5f)
        lineTo(11.5f, 14.5f)
    }

private val Fingerprint: ImageVector =
    lineIcon("fingerprint") {
        moveTo(5.2f, 8.6f)
        curveTo(6.6f, 5.6f, 9.1f, 4f, 12f, 4f)
        curveTo(14.9f, 4f, 17.4f, 5.6f, 18.8f, 8.6f)
        moveTo(4.6f, 13.2f)
        curveTo(4.6f, 9.4f, 7.9f, 6.8f, 12f, 6.8f)
        curveTo(16.1f, 6.8f, 19.4f, 9.4f, 19.4f, 13.2f)
        moveTo(7.6f, 18.6f)
        curveTo(7.2f, 17.2f, 7.4f, 15.2f, 7.4f, 13.6f)
        curveTo(7.4f, 11.2f, 9.4f, 9.6f, 12f, 9.6f)
        curveTo(14.6f, 9.6f, 16.6f, 11.2f, 16.6f, 13.6f)
        curveTo(16.6f, 15.6f, 16.2f, 17.6f, 15.4f, 19.6f)
        moveTo(12f, 12.6f)
        curveTo(12f, 15.4f, 11.6f, 18f, 10.4f, 20.4f)
        moveTo(13.9f, 20.6f)
        curveTo(13.6f, 19.8f, 13.8f, 18f, 13.9f, 16.6f)
    }

private val Face: ImageVector =
    lineIcon("face") {
        moveTo(3.5f, 8f)
        lineTo(3.5f, 5.5f)
        curveTo(3.5f, 4.4f, 4.4f, 3.5f, 5.5f, 3.5f)
        lineTo(8f, 3.5f)
        moveTo(16f, 3.5f)
        lineTo(18.5f, 3.5f)
        curveTo(19.6f, 3.5f, 20.5f, 4.4f, 20.5f, 5.5f)
        lineTo(20.5f, 8f)
        moveTo(20.5f, 16f)
        lineTo(20.5f, 18.5f)
        curveTo(20.5f, 19.6f, 19.6f, 20.5f, 18.5f, 20.5f)
        lineTo(16f, 20.5f)
        moveTo(8f, 20.5f)
        lineTo(5.5f, 20.5f)
        curveTo(4.4f, 20.5f, 3.5f, 19.6f, 3.5f, 18.5f)
        lineTo(3.5f, 16f)
        moveTo(8.8f, 9f)
        lineTo(8.8f, 10.4f)
        moveTo(15.2f, 9f)
        lineTo(15.2f, 10.4f)
        moveTo(12.2f, 9f)
        lineTo(12.2f, 13.2f)
        lineTo(11.2f, 13.2f)
        moveTo(9f, 15.6f)
        curveTo(10.6f, 17f, 13.4f, 17f, 15f, 15.6f)
    }
