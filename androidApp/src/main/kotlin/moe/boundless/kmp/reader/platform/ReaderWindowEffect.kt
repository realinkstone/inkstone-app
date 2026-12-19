package moe.boundless.kmp.reader.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.feature.reader.rules.WindowTrigger

/**
 * Applies the shared [WindowPlan] to the activity's window while the reader is in the composition: the bars, the cutout, keep awake
 * and the orientation. It applies the plan whenever it changes and, because OEM skins (the owner's Honor phone) drop sticky immersive
 * mode on a transient focus loss and leave a black gap where the status bar was, again when the window regains focus, on every
 * resume and once after the first frame. Each trigger goes to [moe.boundless.feature.reader.rules.WindowReapply], which decides.
 * On dispose it restores what it changed.
 */
@Composable
internal fun ReaderWindowEffect(plan: WindowPlan) {
    val view = LocalView.current
    // No activity (a preview) means no window to change; the effects below then do nothing.
    val applier =
        remember(view) {
            view.context.findActivity()?.let { activity ->
                val surface = ActivityWindowSurface(activity)
                WindowApplier(surface, KeepAwakeOwners.Shared, ownerToken(surface), Build.VERSION.SDK_INT)
            }
        }
    val latest by rememberUpdatedState(plan)

    LaunchedEffect(applier, plan) { applier?.onTrigger(WindowTrigger.PlanChanged, plan) }
    LaunchedEffect(applier) {
        withFrameNanos { }
        applier?.onTrigger(WindowTrigger.FirstFrame, latest)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { applier?.onTrigger(WindowTrigger.Resume, latest) }
    DisposableEffect(view, applier) {
        val listener =
            ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                applier?.onTrigger(focusTrigger(hasFocus), latest)
            }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
        }
    }
    DisposableEffect(applier) { onDispose { applier?.dispose() } }
}

/** Gaining focus reapplies an immersive plan, losing it never does. */
internal fun focusTrigger(hasFocus: Boolean): WindowTrigger = if (hasFocus) WindowTrigger.FocusGained else WindowTrigger.FocusLost

/** A token for the screen lock that no other reader shares: the window surface of this effect is its own object. */
internal fun ownerToken(owner: Any): String = "reader:${System.identityHashCode(owner)}"

internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
