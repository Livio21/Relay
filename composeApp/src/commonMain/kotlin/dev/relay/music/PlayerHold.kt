package dev.relay.music

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.player.HoldPoint
import dev.relay.music.player.PressPoint
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Held this long without moving, a control does its second thing. */
internal const val HOLD_MS = 350L
private const val WIND_EVERY_MS = 110L
private const val WINDS_FOR_SCREEN_READER = 5

/** What a control winds while it is held, in every layout that shows it. */
internal val PressPoint.winds: HoldPoint?
    get() = when (this) {
        PressPoint.PREVIOUS -> HoldPoint.WIND_BACK
        PressPoint.NEXT -> HoldPoint.WIND_FORWARD
        else -> null
    }

/**
 * One tap and one hold on a control, the same everywhere: the same strong tick when the hold takes,
 * and the hold named for screen readers.
 */
@Composable
internal fun Modifier.tapAndHold(
    label: String,
    onTap: () -> Unit,
    holdLabel: String? = null,
    onHold: (() -> Unit)? = null,
    haptic: HapticAction? = HapticAction.TRANSPORT_PRESS,
    interactions: MutableInteractionSource? = null,
    reaction: RelayReaction = RelayReaction(),
): Modifier {
    val haptics = LocalRelayHaptics.current
    return semantics { contentDescription = label }.rightPress(onHold).combinedClickable(
        interactionSource = interactions,
        indication = reaction.copy(still = rememberRelayReduceMotion()),
        role = Role.Button,
        onLongClickLabel = holdLabel,
        onLongClick = onHold?.let { hold ->
            {
                haptics.perform(HapticAction.HOLD)
                hold()
            }
        },
        hapticFeedbackEnabled = false,
    ) {
        haptic?.let(haptics::perform)
        onTap()
    }
}

/** On a computer the other mouse button does what holding does. */
@Composable
private fun Modifier.rightPress(onPress: (() -> Unit)?): Modifier {
    if (onPress == null) return this
    val press by rememberUpdatedState(onPress)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && event.changes.none { it.isConsumed }) {
                    event.changes.forEach { it.consume() }
                    press()
                }
            }
        }
    }
}

/**
 * Connects a control to one of the player's functions: a tap presses it, a hold opens the function's
 * own options, and the arrows wind for as long as they are held.
 */
@Composable
internal fun Modifier.pressPoint(
    player: PlayerFunctions,
    point: PressPoint,
    hold: HoldPoint? = point.winds,
    haptic: HapticAction? = point.haptic,
    interactions: MutableInteractionSource? = null,
    reaction: RelayReaction = RelayReaction(),
    onWinding: (Boolean) -> Unit = {},
): Modifier {
    val sheet = point.takeIf { hold == null }?.let(player::heldSheet)
    return windsWhileHeld(player, hold, onWinding).tapAndHold(
        label = player.label(point),
        onTap = { player.press(point) },
        holdLabel = sheet?.let { "Open ${it.title.lowercase()}" },
        onHold = sheet?.let { { player.showSheet(it) } },
        haptic = haptic,
        interactions = interactions,
        reaction = reaction,
    )
}

/**
 * Winds while the finger stays down. It only starts once the finger has kept still for [HOLD_MS], so
 * a tap and a drag of the page work as before, and from then on nothing else gets the touch.
 */
@Composable
internal fun Modifier.windsWhileHeld(player: PlayerFunctions, point: HoldPoint?, onWinding: (Boolean) -> Unit = {}): Modifier {
    if (point == null) return this
    val newest by rememberUpdatedState(player)
    val report by rememberUpdatedState(onWinding)
    val haptics by rememberUpdatedState(LocalRelayHaptics.current)
    val scope = rememberCoroutineScope()
    val winder = remember(scope) { Winder({ newest }, scope) }
    return semantics {
        customActions = listOf(
            CustomAccessibilityAction(player.label(point)) {
                winder.step(point, WINDS_FOR_SCREEN_READER)
                true
            },
        )
    }.pointerInput(point) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val endedEarly = withTimeoutOrNull(HOLD_MS) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (endedEarly == true) return@awaitEachGesture
            haptics.perform(HapticAction.HOLD)
            report(true)
            winder.start(point)
            try {
                while (true) {
                    val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                    changes.forEach { it.consume() }
                    if (changes.none { it.id == down.id && it.pressed }) break
                }
            } finally {
                winder.stop()
                report(false)
                haptics.perform(HapticAction.KEY_UP)
            }
        }
    }
}

/** Winds through the host's own tape where there is one, and in steps where there isn't. */
internal class Winder(private val player: () -> PlayerFunctions, private val scope: CoroutineScope) {
    private val move = PlayerFunctions.Move(player)
    private var steps: Job? = null
    private var onTape: ((HoldPoint?) -> Unit)? = null

    fun start(point: HoldPoint) {
        stop()
        onTape = player().onWind
        onTape?.invoke(point) ?: run {
            steps = scope.launch {
                move.begin()
                while (true) {
                    move.wind(point)
                    delay(WIND_EVERY_MS)
                }
            }
        }
    }

    fun stop() {
        steps?.cancel()
        steps = null
        onTape?.invoke(null)
        onTape = null
    }

    fun step(point: HoldPoint, times: Int) {
        move.begin()
        repeat(times) { move.wind(point) }
    }
}
