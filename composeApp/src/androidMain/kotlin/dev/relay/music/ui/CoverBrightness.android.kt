package dev.relay.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import java.util.function.Consumer

/** From Android 15 an app can say how bright HDR gets. Before that it would always be as bright as possible. */
@Composable
internal actual fun screenHasHdr(): Boolean {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    return remember(view, configuration) {
        Build.VERSION.SDK_INT >= 35 && view.context.activity() != null && (configuration.isScreenHdr || view.context.display.isHdr)
    }
}

@Composable
internal actual fun BrightWindow(times: Float?, onAllowed: (Float) -> Unit) {
    if (Build.VERSION.SDK_INT < 35 || times == null) return
    val view = LocalView.current
    val window = remember(view) { view.context.activity()?.window } ?: return
    val report by rememberUpdatedState(onAllowed)
    DisposableEffect(window, times) {
        window.colorMode = ActivityInfo.COLOR_MODE_HDR
        window.desiredHdrHeadroom = times
        onDispose { }
    }
    DisposableEffect(window) {
        val display = view.context.display
        val listener = Consumer<Display> { report(it.hdrSdrRatio) }
        val tells = display.isHdrSdrRatioAvailable
        if (tells) {
            report(display.hdrSdrRatio)
            display.registerHdrSdrRatioChangedListener(view.context.mainExecutor, listener)
        } else report(Float.MAX_VALUE)
        onDispose {
            if (tells) display.unregisterHdrSdrRatioChangedListener(listener)
            window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            window.desiredHdrHeadroom = 0f
            report(1f)
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
