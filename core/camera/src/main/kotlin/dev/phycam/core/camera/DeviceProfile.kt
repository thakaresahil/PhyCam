package dev.phycam.core.camera

import android.app.ActivityManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.ceil

/**
 * What this phone's cameras can do, read once at first launch. Capabilities and hardware level are for
 * the main back camera; [extensions] lists the CameraX extensions (HDR, NIGHT) each lens offers and
 * whether they run alongside frame analysis.
 */
data class DeviceProfile(
    val raw: Boolean,
    val manualSensor: Boolean,
    val burstCapture: Boolean,
    val hardwareLevel: String,
    val ramGb: Int,
    val extensions: Map<String, List<String>>,
) {
    /** Fusion holds six full-size frames, so it needs a phone with room for them. */
    val fusion get() = ramGb >= FUSION_RAM_GB

    /** Extension [name] ("HDR" or "NIGHT") on the [front] or back lens, usable with frame analysis. */
    fun hasExtension(front: Boolean, name: String) = extensions[lens(front)].orEmpty().contains("$name+analysis")

    fun describe() = "RAW $raw, manual sensor $manualSensor, burst $burstCapture, level $hardwareLevel, RAM $ramGb GB\n" +
        extensions.entries.joinToString("\n") { (lens, list) -> "$lens: ${list.ifEmpty { listOf("no extensions") }.joinToString()}" }

    fun encode() = listOf("raw=$raw", "manual=$manualSensor", "burst=$burstCapture", "level=$hardwareLevel", "ram=$ramGb") +
        extensions.map { (lens, list) -> "ext.$lens=${list.joinToString(",")}" }

    companion object {
        const val FUSION_RAM_GB = 6
        private const val GIB = 1024.0 * 1024 * 1024
        private const val PREFS_KEY = "device_profile"

        fun lens(front: Boolean) = if (front) "front" else "back"

        private fun decode(lines: Set<String>): DeviceProfile? {
            val map = lines.associate { it.substringBefore('=') to it.substringAfter('=') }
            return DeviceProfile(
                raw = map["raw"]?.toBoolean() ?: return null,
                manualSensor = map["manual"]?.toBoolean() ?: return null,
                burstCapture = map["burst"]?.toBoolean() ?: return null,
                hardwareLevel = map["level"] ?: return null,
                ramGb = map["ram"]?.toIntOrNull() ?: return null,
                extensions = map.filterKeys { it.startsWith("ext.") }
                    .map { (k, v) -> k.removePrefix("ext.") to v.split(',').filter(String::isNotEmpty) }.toMap(),
            )
        }

        /** The stored profile, or a fresh one read from the cameras and stored. */
        suspend fun load(context: Context): DeviceProfile {
            val prefs = context.getSharedPreferences("phycam", Context.MODE_PRIVATE)
            prefs.getStringSet(PREFS_KEY, null)?.let(::decode)?.let { return it }
            return read(context).also { prefs.edit().putStringSet(PREFS_KEY, it.encode().toSet()).apply() }
        }

        private suspend fun read(context: Context): DeviceProfile {
            val manager = context.getSystemService(CameraManager::class.java)
            val back = manager.cameraIdList.map { manager.getCameraCharacteristics(it) }
                .firstOrNull { it.get(CameraCharacteristics.LENS_FACING) == CameraMetadata.LENS_FACING_BACK }
            val caps = back?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
            val level = when (back?.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "UNKNOWN"
            }
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            // The OS keeps some memory back (an 8 GB phone reports about 6.9 GiB); round up to the next even size.
            val ramGb = ceil(memory.totalMem / GIB / 2).toInt() * 2

            val provider = ProcessCameraProvider.getInstance(context).await(context)
            val extensions = ExtensionsManager.getInstanceAsync(context, provider).await(context)
            val lenses = listOf(false, true).associate { front ->
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                lens(front) to EXTENSIONS.flatMap { (name, mode) ->
                    val available = runCatching { extensions.isExtensionAvailable(selector, mode) }.getOrDefault(false)
                    when {
                        !available -> emptyList()
                        extensions.isImageAnalysisSupported(selector, mode) -> listOf(name, "$name+analysis")
                        else -> listOf(name)
                    }
                }
            }
            return DeviceProfile(
                raw = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps,
                manualSensor = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps,
                burstCapture = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE in caps,
                hardwareLevel = level,
                ramGb = ramGb,
                extensions = lenses,
            )
        }

        private val EXTENSIONS = listOf("HDR" to ExtensionMode.HDR, "NIGHT" to ExtensionMode.NIGHT)
    }
}

internal suspend fun <T> ListenableFuture<T>.await(context: Context): T = suspendCancellableCoroutine { cont ->
    addListener({
        try {
            cont.resume(get())
        } catch (e: Exception) {
            cont.resumeWithException(e.cause ?: e)
        }
    }, ContextCompat.getMainExecutor(context))
}
