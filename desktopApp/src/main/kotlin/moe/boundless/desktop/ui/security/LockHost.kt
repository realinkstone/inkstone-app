package moe.boundless.desktop.ui.security

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.inkstone.ui.app.security.InkLockCover
import app.inkstone.ui.app.security.InkLockLayer
import app.inkstone.ui.app.security.rememberInkShade
import kotlinx.coroutines.delay
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.WindowKeys
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.desktop.webview.BrowserLock
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import moe.boundless.kmp.ui.panel.LocalAppLocked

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

/** The lock screen, or the plain cover, over everything the window shows, in Inkstone's ink. Drawn last, above notices and questions. */
@Composable
internal fun LockCover(keys: WindowKeys) {
    val koin = LocalKoin.current
    val gate = remember(koin) { koin.get<AppLockGate>() }
    val state by gate.state.collectAsState()
    val appearance = remember(koin) { koin.get<AppearancePreferences>() }
    val shade = rememberInkShade(appearance, isSystemInDarkTheme())
    val focused = LocalWindowInfo.current.isWindowFocused
    val animate = !LocalReduceMotion.current
    val typing = !state.keypadLocked && state.phase in setOf(LockPhase.Pin, LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain)
    when {
        state.blocksApp -> {
            Box(
                Modifier.fillMaxSize().pinTyping(typing, { gate.onEvent(LockEvent.Digit(it)) }, { gate.onEvent(LockEvent.Backspace) }),
            ) {
                InkLockLayer(state, gate::onEvent, dark = shade.dark, black = shade.black, animate = animate)
            }
        }

        // A window nobody has touched for the Lock After time: the plain cover, which takes every touch.
        keys.idleHidden -> {
            InkLockCover(dark = shade.dark, black = shade.black)
        }

        state.coverShown && !focused -> {
            InkLockLayer(state, gate::onEvent, dark = shade.dark, black = shade.black, animate = animate)
        }
    }
}
