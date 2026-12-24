package dev.relay.music.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.MotionDurationScale
import kotlin.math.abs

/** Parallax factors, as a fraction of the layer's own width, for one page of horizontal travel. */
internal object RelayParallax {
    const val AMBIENT = 0.14f
    const val ARTWORK = 0.05f
    const val IDENTITY = 0.02f
}

/**
 * The current Now Playing page offset — 0 at rest, +1 during a full swipe to the next section.
 * It is read lazily inside graphicsLayer, so scrolling never recomposes the page.
 */
internal val LocalPlayerParallax = compositionLocalOf<() -> Float> { { 0f } }

/** How many pages the background has been passed by, so every place that draws it draws it alike. */
internal val LocalAmbientParallax = compositionLocalOf<() -> Float> { { 0f } }

/**
 * True when the platform's animator scale is zero ("Remove animations"). Parallax is decoration:
 * at zero the offsets become 0 while the pivot still swipes, and every other animation still runs
 * on the system's chosen scale.
 */
@Composable
internal fun rememberRelayReduceMotion(): Boolean {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        (scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 0f
    }
}

/** The signed fraction away from rest for [page], continuous across the snap midpoint. */
internal fun pagerParallaxOffset(pagerState: PagerState, page: Int): Float =
    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction

/** A value of the sections [pagerState] is between, blended by how far it has been turned. */
internal fun PagerState.blend(value: (Int) -> Float): Float {
    val part = currentPageOffsetFraction
    val here = value(currentPage)
    return if (part == 0f) here else here + (value(currentPage + if (part > 0f) 1 else -1) - here) * abs(part)
}
