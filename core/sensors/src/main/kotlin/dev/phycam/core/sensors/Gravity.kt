package dev.phycam.core.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dev.phycam.core.model.SensorState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Phone orientation from the fused gravity sensor. Emits nothing on devices without one. */
fun Context.orientationFlow(): Flow<SensorState> = callbackFlow {
    val manager = getSystemService(SensorManager::class.java)
    val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val (x, y, z) = event.values
            trySend(SensorState.fromGravity(x, y, z))
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (gravity != null) manager.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
    awaitClose { manager.unregisterListener(listener) }
}
