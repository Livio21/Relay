package dev.relay.music.phone

import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.HapticPattern
import dev.relay.music.haptics.Haptics
import dev.relay.music.haptics.ResolvedHaptic
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle

/** Relay's feedback patterns in the taps an iPhone can give. */
internal class PhoneHaptics(
    private val scope: CoroutineScope,
    private val resolve: (HapticAction) -> ResolvedHaptic?,
) : Haptics {
    private val light = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
    private val medium = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
    private val heavy = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy)
    private val soft = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleSoft)

    override fun perform(action: HapticAction) {
        val (pattern, amplitude) = resolve(action) ?: return
        val strength = amplitude / 255.0
        when (pattern) {
            HapticPattern.NONE -> Unit
            HapticPattern.CLICK -> medium.tap(strength)
            HapticPattern.TICK -> light.tap(strength)
            HapticPattern.THUD -> heavy.tap(strength)
            HapticPattern.SOFT -> soft.tap(strength)
            HapticPattern.DOUBLE_CLICK -> twice(medium, strength, strength)
            HapticPattern.RISE -> twice(light, strength / 2, strength)
        }
    }

    private fun twice(generator: UIImpactFeedbackGenerator, first: Double, second: Double) {
        generator.tap(first)
        scope.launch {
            delay(80.milliseconds)
            generator.tap(second)
        }
    }

    private fun UIImpactFeedbackGenerator.tap(strength: Double) {
        impactOccurredWithIntensity(strength)
        prepare()
    }
}
