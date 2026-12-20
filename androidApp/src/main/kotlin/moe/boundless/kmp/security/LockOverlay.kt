package moe.boundless.kmp.security

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.inkstone.ui.app.security.InkLockLayer
import app.inkstone.ui.app.security.rememberInkShade
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.panel.LocalAppLocked
import org.koin.compose.koinInject

/**
 * Draws the app and, over it, what App Lock asks for. The app stays composed underneath, so its screens keep their place through a
 * lock, but it is hidden from touch and from a screen reader while the overlay is up. The overlay is Inkstone's, in the app's own
 * light or dark. The lifecycle goes to the gate: a pause is leaving the front, a stop is leaving for real, a resume is
 * coming back.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LockOverlay(
    gate: AppLockGate,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state by gate.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { gate.onEvent(LockEvent.LeftFront(background = false)) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { gate.onEvent(LockEvent.LeftFront(background = true)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { gate.onEvent(LockEvent.ReturnedToFront) }
    // The overlay is outside the shell's subtree, so it exposes its own tags as resource ids for the tests and benchmarks.
    Box(modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        CompositionLocalProvider(LocalAppLocked provides state.blocksApp) {
            Box(if (state.blocksApp) Modifier.clearAndSetSemantics { } else Modifier) { content() }
        }
        if (state.blocksApp) {
            // Back leaves the app as from the system's own lock and never reaches the screens kept underneath. Composed with the
            // lock, it is the newest handler, so it comes before theirs.
            val activity = LocalActivity.current
            BackHandler { activity?.moveTaskToBack(true) }
        }
        if (state.blocksApp || state.coverShown) {
            val shade = rememberInkShade(koinInject(), isSystemInDarkTheme())
            InkLockLayer(
                state,
                gate::onEvent,
                dark = shade.dark,
                black = shade.black,
                contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
                animate = !rememberReduceMotion(),
            )
        }
    }
}
