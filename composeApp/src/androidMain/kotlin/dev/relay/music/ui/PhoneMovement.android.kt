package dev.relay.music.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect

internal actual val phoneCanMove: Boolean = true

@Composable
internal actual fun PhoneMovement(onTurned: (rotation: FloatArray, quarterTurns: Int, seconds: Double) -> Unit) {
    val report by rememberUpdatedState(onTurned)
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        val sensors = view.context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        // Doesn't use the compass, so magnets and cases don't disturb it. It needs no permission.
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val rotation = FloatArray(9)
            private val turned = FloatArray(4)

            override fun onSensorChanged(event: SensorEvent) {
                // Some phones send more numbers than Android's own function accepts.
                event.values.copyInto(turned, endIndex = minOf(4, event.values.size))
                SensorManager.getRotationMatrixFromVector(rotation, turned)
                report(rotation, view.display?.rotation ?: 0, event.timestamp / 1e9)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { sensors?.unregisterListener(listener) }
    }
}
