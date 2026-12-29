package dev.relay.music.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt

/** True for a page that visibly isn't in its place yet. The last hair of a movement doesn't hold taps back. */
internal fun offPlace(pages: Float): Boolean = abs(pages - pages.roundToInt()) > 0.02f

/**
 * Keeps everything inside from taking a swipe for a tap: a press that began while the page was [moving]
 * does nothing, and neither does one that slid further than a tap does. Drags and scrolls work as before,
 * because only the lift of a finger that nothing has followed is taken away.
 */
@Composable
internal fun Modifier.tapsWhenStill(moving: () -> Boolean): Modifier {
    val movingNow by rememberUpdatedState(moving)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var swiped = movingNow()
            var followed = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (swiped && !followed) change.consume()
                    break
                }
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) swiped = true
                if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) followed = true
            }
        }
    }
}
