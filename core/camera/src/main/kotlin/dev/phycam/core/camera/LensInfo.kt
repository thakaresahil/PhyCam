package dev.phycam.core.camera

import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import dev.phycam.core.model.LensState

/** The bound camera's focal length, sensor size and current zoom; null if the camera does not report them. */
@OptIn(ExperimentalCamera2Interop::class)
fun Camera.lensState(front: Boolean): LensState? {
    val info = Camera2CameraInfo.from(cameraInfo)
    val focal = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
    val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    return LensState(focal, sensor.width, sensor.height, cameraInfo.zoomState.value?.zoomRatio ?: 1f, front)
}
