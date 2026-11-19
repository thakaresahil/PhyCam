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
import kotlin.math.sqrt

/**
 * Phone orientation from the fused gravity sensor, with shake from the gyroscope. Emits nothing on
 * devices without a gravity sensor.
 */
fun Context.orientationFlow(): Flow<SensorState> = callbackFlow {
    val manager = getSystemService(SensorManager::class.java)
    val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    val gyro = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val speeds = ArrayDeque<Pair<Long, Float>>()
    var last: SensorState? = null
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val (x, y, z) = event.values
            if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
                speeds.addLast(event.timestamp to sqrt(x * x + y * y + z * z))
                while (event.timestamp - speeds.first().first > SHAKE_WINDOW_NANOS) speeds.removeFirst()
                last = last?.copy(shake = speeds.map { it.second }.average().toFloat())
            } else {
                // Only gravity readings are sent, so the gyroscope does not double the screen's updates.
                last = SensorState.fromGravity(x, y, z).copy(shake = last?.shake ?: 0f).also { trySend(it) }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (gravity != null) manager.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
    if (gyro != null) manager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_UI)
    awaitClose { manager.unregisterListener(listener) }
}

private const val SHAKE_WINDOW_NANOS = 300_000_000L
