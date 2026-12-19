package app.inkstone.ui.ink

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

/** The app's motion: one set of curves and lengths, so every move feels like the same hand. */
public object InkMotion {
    /** Most moves: leaves quickly, settles softly. */
    public val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Things arriving: a longer, calmer settle. */
    public val Enter: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Things leaving: out of the way fast. */
    public val Exit: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    public const val SHORT: Int = 160
    public const val MEDIUM: Int = 280
    public const val LONG: Int = 380

    public fun <T> standard(ms: Int = MEDIUM): FiniteAnimationSpec<T> = tween(ms, easing = Standard)

    /** A small spring with a touch of bounce, for things under a finger. */
    public fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
}

/** Sinks to [scale] while [source] is pressed and springs back on release. */
public fun Modifier.inkPressScale(
    source: MutableInteractionSource,
    scale: Float = 0.97f,
): Modifier =
    composed {
        val pressed by source.collectIsPressedAsState()
        val s by animateFloatAsState(if (pressed) scale else 1f, InkMotion.press(), label = "press")
        Modifier.graphicsLayer {
            scaleX = s
            scaleY = s
        }
    }

/** A click with the ink wash and a small sink under the finger. [scale] 1 keeps the size (rows that span the screen). */
public fun Modifier.inkClickable(
    enabled: Boolean = true,
    role: Role? = null,
    scale: Float = 0.97f,
    onClick: () -> Unit,
): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        (if (scale < 1f) Modifier.inkPressScale(source, scale) else Modifier)
            .clickable(source, LocalIndication.current, enabled = enabled, role = role, onClick = onClick)
    }
