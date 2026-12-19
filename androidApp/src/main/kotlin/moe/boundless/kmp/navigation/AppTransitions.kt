package moe.boundless.kmp.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute

/*
 * How the NavHost moves between the tabs and a pushed page. The library default is a 700 ms cross fade for everything, which keeps
 * two whole screens drawing for most of a second on every tap. A page slides in from the end over a tab scaffold that moves a
 * quarter of the way, and a tab switch is not here at all: it happens inside the scaffold, not between destinations. The reader does
 * not slide: it whooshes, the chapter rushing up from slightly too close while the page behind recedes, and back again on leaving.
 */

private const val FADE_MS = 120
private const val SLIDE_MS = 260
private const val PARALLAX_DIVISOR = 4
private const val FLIGHT_FADE_MS = 240
private const val WHOOSH_MS = 380
private const val WHOOSH_FADE_MS = 220
private const val WHOOSH_CLOSE = 1.14f
private const val WHOOSH_FAR = 0.9f

// A fast start that settles gently, the feel of a camera pushing through.
private val WhooshEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** The key of the title page [this] is, or null when it is another destination. */
internal fun NavBackStackEntry.seriesFlightKey(): String? =
    if (destination.hasRoute<SeriesDest>()) {
        toRoute<SeriesDest>().let {
            coverFlightKey(it.sourceId, it.mangaId)
        }
    } else {
        null
    }

/** A series page opening from the cover that was tapped: it only fades in, because its cover does the travelling. */
internal fun flightEnter(): EnterTransition = fadeIn(tween(FLIGHT_FADE_MS))

/** Whether [this] is the reader, which opens and closes with the whoosh instead of the page slide. */
internal fun NavBackStackEntry.isReader(): Boolean = destination.hasRoute<ReaderDest>()

/** A page opened on top of the current one. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.pushEnter(): EnterTransition =
    slideIntoContainer(SlideDirection.Start, tween(SLIDE_MS)) + fadeIn(tween(FADE_MS))

/** The page or the tabs under a new page. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.pushExit(): ExitTransition =
    slideOutOfContainer(SlideDirection.Start, tween(SLIDE_MS), targetOffset = { it / PARALLAX_DIVISOR }) + fadeOut(tween(FADE_MS))

/** The page or the tabs under the page that was left. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    slideIntoContainer(SlideDirection.End, tween(SLIDE_MS), initialOffset = { it / PARALLAX_DIVISOR }) + fadeIn(tween(FADE_MS))

/** The page that was left. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    slideOutOfContainer(SlideDirection.End, tween(SLIDE_MS)) + fadeOut(tween(FADE_MS))

/** The reader opening: it rushes in from slightly too close and settles. Reduce Motion is a plain fade. */
internal fun readerEnter(reduceMotion: Boolean): EnterTransition =
    if (reduceMotion) {
        fadeIn(tween(FADE_MS))
    } else {
        fadeIn(tween(WHOOSH_FADE_MS)) + scaleIn(initialScale = WHOOSH_CLOSE, animationSpec = tween(WHOOSH_MS, easing = WhooshEasing))
    }

/** The page under the reader as it opens: it recedes and fades behind the rush. */
internal fun readerOpenedExit(reduceMotion: Boolean): ExitTransition =
    if (reduceMotion) {
        fadeOut(tween(FADE_MS))
    } else {
        fadeOut(tween(WHOOSH_MS)) + scaleOut(targetScale = WHOOSH_FAR, animationSpec = tween(WHOOSH_MS, easing = WhooshEasing))
    }

/** The page under the reader as it closes: it returns from far away. */
internal fun readerClosedEnter(reduceMotion: Boolean): EnterTransition =
    if (reduceMotion) {
        fadeIn(tween(FADE_MS))
    } else {
        fadeIn(tween(WHOOSH_FADE_MS)) + scaleIn(initialScale = WHOOSH_FAR, animationSpec = tween(WHOOSH_MS, easing = WhooshEasing))
    }

/** The reader closing: it rushes past the camera and fades. */
internal fun readerExit(reduceMotion: Boolean): ExitTransition =
    if (reduceMotion) {
        fadeOut(tween(FADE_MS))
    } else {
        fadeOut(tween(WHOOSH_FADE_MS)) + scaleOut(targetScale = WHOOSH_CLOSE, animationSpec = tween(WHOOSH_MS, easing = WhooshEasing))
    }
