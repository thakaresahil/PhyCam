package dev.phycam.core.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.MeteringPoint
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import kotlin.math.hypot

/**
 * Keeps focus and exposure on the face, refreshed when it moves more than 10% of the frame and at
 * most once a second, and steps exposure down while the face's highlights clip. Call from one thread.
 */
class FaceMeter(private val camera: Camera) {
    private var lastX = Float.NaN
    private var lastY = Float.NaN
    private var lastAt = Long.MIN_VALUE / 2

    /**
     * [x], [y]: face centre, normalised to the upright analysis frame, or null with no face;
     * [rotationDegrees] is that frame's rotation from the sensor. [clipped] is the share of face pixels
     * at luma 250 or more.
     */
    fun update(x: Float?, y: Float?, rotationDegrees: Int, clipped: Float, nowNanos: Long) {
        val control = camera.cameraControl
        if (x == null || y == null) {
            if (!lastX.isNaN()) {
                control.cancelFocusAndMetering()
                control.setExposureCompensationIndex(0)
                lastX = Float.NaN
            }
            return
        }
        if (nowNanos - lastAt < MIN_GAP) return
        val exposure = camera.cameraInfo.exposureState
        if (clipped > CLIPPED && exposure.exposureCompensationIndex > exposure.exposureCompensationRange.lower) {
            control.setExposureCompensationIndex(exposure.exposureCompensationIndex - 1)
            lastAt = nowNanos
        }
        if (!lastX.isNaN() && hypot(x - lastX, y - lastY) < MOVED) return
        control.startFocusAndMetering(
            FocusMeteringAction.Builder(sensorPoint(x, y, rotationDegrees), FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE).disableAutoCancel().build(),
        )
        lastX = x
        lastY = y
        lastAt = nowNanos
    }

    private companion object {
        const val MIN_GAP = 1_000_000_000L
        const val MOVED = 0.1f
        const val CLIPPED = 0.02f
    }
}

/** A point given in the upright frame, turned back into the sensor's own orientation. */
private fun sensorPoint(u: Float, v: Float, rotationDegrees: Int): MeteringPoint {
    val (x, y) = when (rotationDegrees) {
        90 -> v to 1 - u
        180 -> 1 - u to 1 - v
        270 -> 1 - v to u
        else -> u to v
    }
    return SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(x, y)
}

/**
 * Pins auto-exposure to 30 fps while the subject moves, so each frame's exposure stays at 1/30 s or
 * shorter; [on] false hands the frame rate back to the camera. With [floor] (manual-sensor phones), the
 * exposure is also capped at 1/250 s, with ISO raised to keep the brightness, up to the camera's maximum.
 */
@OptIn(ExperimentalCamera2Interop::class)
fun Camera.holdThirtyFps(on: Boolean, floor: ExposureStats? = null) {
    val control = Camera2CameraControl.from(cameraControl)
    if (!on) {
        control.clearCaptureRequestOptions()
        return
    }
    val options = CaptureRequestOptions.Builder().setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(30, 30))
    val maxIso = Camera2CameraInfo.from(cameraInfo).getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.upper
    if (floor != null && maxIso != null && floor.exposureNanos > MOTION_EXPOSURE && floor.iso > 0) {
        val iso = (floor.iso.toLong() * floor.exposureNanos / MOTION_EXPOSURE).toInt().coerceAtMost(maxIso)
        options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, MOTION_EXPOSURE)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            .setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, FRAME_NANOS)
    }
    control.setCaptureRequestOptions(options.build())
}

/** 1/250 s: short enough to freeze a walking subject. */
private const val MOTION_EXPOSURE = 4_000_000L
private const val FRAME_NANOS = 33_333_333L
