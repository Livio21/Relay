@file:OptIn(ExperimentalForeignApi::class)

package dev.relay.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown

internal actual val phoneCanMove: Boolean = true

// Apple asks an app to have only one of these.
private val motion by lazy { CMMotionManager() }

@Composable
internal actual fun PhoneMovement(onTurned: (rotation: FloatArray, quarterTurns: Int, seconds: Double) -> Unit) {
    val report by rememberUpdatedState(onTurned)
    val screen = LocalUIViewController.current
    DisposableEffect(screen) {
        val rotation = FloatArray(9)
        motion.deviceMotionUpdateInterval = 1.0 / 60
        // Doesn't use the compass. It needs no permission, and stops by itself while Relay is in the background.
        motion.startDeviceMotionUpdatesToQueue(NSOperationQueue.mainQueue) { news, _ ->
            if (news == null) return@startDeviceMotionUpdatesToQueue
            // Android's nine numbers turn the phone's directions into the room's; Apple's go the other way.
            news.attitude.rotationMatrix.useContents {
                rotation[0] = m11.toFloat(); rotation[1] = m21.toFloat(); rotation[2] = m31.toFloat()
                rotation[3] = m12.toFloat(); rotation[4] = m22.toFloat(); rotation[5] = m32.toFloat()
                rotation[6] = m13.toFloat(); rotation[7] = m23.toFloat(); rotation[8] = m33.toFloat()
            }
            val quarterTurns = when (screen.view.window?.windowScene?.interfaceOrientation) {
                UIInterfaceOrientationLandscapeRight -> 1
                UIInterfaceOrientationPortraitUpsideDown -> 2
                UIInterfaceOrientationLandscapeLeft -> 3
                else -> 0
            }
            report(rotation, quarterTurns, news.timestamp)
        }
        onDispose { motion.stopDeviceMotionUpdates() }
    }
}
