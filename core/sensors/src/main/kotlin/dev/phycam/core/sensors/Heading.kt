package dev.phycam.core.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.atan2

/**
 * The compass direction the back lens points, in degrees clockwise from north, from the rotation
 * vector sensor. Emits nothing on devices without one.
 */
fun Context.headingFlow(): Flow<Float> = callbackFlow {
    val manager = getSystemService(SensorManager::class.java)
    val sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val matrix = FloatArray(9)
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(matrix, event.values)
            // The back lens looks along the device's -z; its world east and north parts give the bearing.
            val east = -matrix[2]
            val north = -matrix[5]
            trySend(((Math.toDegrees(atan2(east, north).toDouble()) + 360) % 360).toFloat())
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    awaitClose { manager.unregisterListener(listener) }
}
