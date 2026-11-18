package dev.phycam.core.sensors

import dev.phycam.core.model.SensorState
import kotlinx.coroutines.flow.Flow

/** Roll, pitch and shake of the phone, from the rotation-vector sensor and gyroscope. */
interface OrientationSource {
    val orientation: Flow<SensorState>
}
