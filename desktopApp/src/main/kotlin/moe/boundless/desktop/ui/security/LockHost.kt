package moe.boundless.desktop.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.WindowKeys
import moe.boundless.desktop.ui.common.dangerInk
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.desktop.webview.BrowserLock
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import moe.boundless.kmp.ui.panel.BrandMark
import moe.boundless.kmp.ui.panel.LocalAppLocked
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.security.MintLockLayer
import moe.boundless.ui.mint.MintColors

private const val IDLE_POLL_MILLIS = 5_000L
private const val IDLE_SETTLE_MILLIS = 5_000L
private const val RELOCK_WAIT_MILLIS = 600L
private const val MILLIS_PER_MINUTE = 60_000L

/** Whether the gate state says the app has to stay hidden, shown or covered. */
internal fun LockUiState.hidesApp(idleHidden: Boolean): Boolean = blocksApp || idleHidden

/**
 * The app under the lock. While the lock holds, the content is not drawn, cannot take the focus and is invisible to a screen reader,
 * and the window's shortcuts stop. The window reports to the gate when it leaves the front (it lost the focus or was minimized) and
 * when it returns. A window nobody has touched for the Lock After time is covered at once and locks at the next touch.
 */
@Composable
internal fun LockGuarded(
    keys: WindowKeys,
    content: @Composable () -> Unit,
) {
    val koin = LocalKoin.current
    val gate = remember(koin) { koin.get<AppLockGate>() }
    val settingsFlow = remember(koin) { koin.get<AppLockPreferences>().settings }
    val state by gate.state.collectAsState()
    val settings by settingsFlow.collectAsState(AppLockSettings())
    val focused = LocalWindowInfo.current.isWindowFocused
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val hidden = state.hidesApp(keys.idleHidden)

    SideEffect { keys.locked = state.blocksApp }
    // Browser windows are other windows of the PC that no cover reaches: they close while the app is hidden.
    SideEffect { BrowserLock.set(keys, hidden) }
    DisposableEffect(keys) { onDispose { BrowserLock.set(keys, false) } }
    LaunchedEffect(gate) { gate.start() }
    LaunchedEffect(focused) {
        gate.onEvent(if (focused) LockEvent.ReturnedToFront else LockEvent.LeftFront(background = false))
    }
    // Idle: tell the gate the user is away once there has been no input for a moment, and cover the window when the Lock After time
    // is up. The next input returns to the gate, which locks if the time has passed.
    LaunchedEffect(settings.isEnabled, settings.graceMinutes, focused) {
        if (!settings.isEnabled || settings.graceMinutes <= 0 || !focused) return@LaunchedEffect
        var away = false
        while (true) {
            delay(IDLE_POLL_MILLIS)
            val idle = System.currentTimeMillis() - lastInput
            if (!away && idle >= IDLE_SETTLE_MILLIS) {
                away = true
                gate.onEvent(LockEvent.LeftFront(background = true))
            }
            if (away && idle >= settings.graceMinutes * MILLIS_PER_MINUTE) keys.idleHidden = true
            if (away && idle < IDLE_SETTLE_MILLIS) away = false
        }
    }
    val touched: () -> Unit = {
        lastInput = System.currentTimeMillis()
        if (keys.idleHidden) {
            gate.onEvent(LockEvent.ReturnedToFront)
            keys.relockPending = true
        }
    }
    LaunchedEffect(keys.relockPending, state.isLocked) {
        if (!keys.relockPending) return@LaunchedEffect
        if (!state.isLocked) delay(RELOCK_WAIT_MILLIS)
        keys.idleHidden = false
        keys.relockPending = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent {
                touched()
                false
            }.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        touched()
                    }
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (hidden) {
                        Modifier.clearAndSetSemantics { }.focusProperties { canFocus = false }.drawWithContent { }
                    } else {
                        Modifier
                    },
                ),
        ) { CompositionLocalProvider(LocalAppLocked provides hidden) { content() } }
    }
}

/** The lock screen, or the plain cover, over everything the window shows. Drawn last, above notices and questions. */
@Composable
internal fun LockCover(keys: WindowKeys) {
    val koin = LocalKoin.current
    val gate = remember(koin) { koin.get<AppLockGate>() }
    val state by gate.state.collectAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    val typing = !state.keypadLocked && state.phase in setOf(LockPhase.Pin, LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain)
    when {
        state.blocksApp -> {
            MintHost {
                Box(
                    Modifier.fillMaxSize().pinTyping(typing, { gate.onEvent(LockEvent.Digit(it)) }, { gate.onEvent(LockEvent.Backspace) }),
                ) {
                    MintLockLayer(state, gate::onEvent, animate = !LocalReduceMotion.current)
                }
            }
        }

        keys.idleHidden -> {
            MintHost { PlainCover() }
        }

        state.coverShown && !focused -> {
            MintHost { MintLockLayer(state, gate::onEvent, animate = !LocalReduceMotion.current) }
        }
    }
}

/** The page colour over a window nobody has touched for the Lock After time, taking every touch. */
@Composable
private fun PlainCover() {
    Box(
        Modifier.fillMaxSize().background(MintColors.Page).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent()
            }
        },
    )
}
