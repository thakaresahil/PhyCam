package dev.phycam.feature.viewfinder

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.view.OrientationEventListener
import android.view.Surface
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phycam.core.camera.bindCamera
import dev.phycam.core.camera.unbindCamera
import dev.phycam.core.camera.saveToGallery
import dev.phycam.core.coach.CueGate
import dev.phycam.core.coach.PoseMatch
import dev.phycam.core.coach.PoseMatcher
import dev.phycam.core.coach.STEP_BACK
import dev.phycam.core.coach.closeUpTip
import dev.phycam.core.coach.edgeCuts
import dev.phycam.core.coach.isCloseUp
import dev.phycam.core.coach.phrase
import dev.phycam.core.coach.analysisPace
import dev.phycam.core.coach.rankPoses
import dev.phycam.core.coach.suggestLook
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Lut
import dev.phycam.core.look.PersonMask
import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.model.SensorState
import dev.phycam.core.model.SessionFrame
import dev.phycam.core.perception.PoseDetection
import dev.phycam.core.poselib.PoseLibrary
import dev.phycam.core.perception.PoseDetector
import dev.phycam.core.perception.SceneSegmenter
import dev.phycam.core.perception.toUprightBitmap
import dev.phycam.core.sensors.orientationFlow
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val SUGGESTIONS = 3
private const val KEY_VOICE = "voice"
private const val KEY_MODE = "coach_mode"

/** How much coaching to show: everything, only the level and crop warnings, or nothing. */
internal enum class CoachMode(val label: String) { FULL("Coach: full"), SUBTLE("Coach: subtle"), OFF("Coach: off") }

private val requiredPermissions = buildList {
    add(Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

/** Camera screen: live preview with the level guide and the pose skeleton on top. */
@Composable
fun ViewfinderScreen(onCaptured: (Uri, LookPreset) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun allGranted() = requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    var granted by remember { mutableStateOf(allGranted()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = allGranted()
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(requiredPermissions.toTypedArray()) }

    if (granted) {
        CameraWithOverlay(onCaptured, modifier)
    } else {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PhyCam needs the camera to coach your photos.")
            Button(onClick = { launcher.launch(requiredPermissions.toTypedArray()) }) { Text("Allow camera") }
        }
    }
}

@Composable
private fun CameraWithOverlay(onCaptured: (Uri, LookPreset) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensors by remember { context.orientationFlow() }
        .collectAsStateWithLifecycle(SensorState(rollDegrees = 0f, pitchDegrees = 90f))
    var detection by remember { mutableStateOf<PoseDetection?>(null) }
    var inferenceMs by remember { mutableStateOf(0L) }
    var sceneInfo by remember { mutableStateOf("") }
    var heat by remember { mutableStateOf(0) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            // A TextureView-backed preview, so the look can be drawn over it as a render effect.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var coverage by remember { mutableStateOf(emptyMap<String, Float>()) }
    var pickedLook by remember { mutableStateOf<LookPreset?>(null) }
    val look = pickedLook ?: suggestLook(coverage)
    val lut = remember(look) { Lut.of(look) }
    var personMask by remember { mutableStateOf<PersonMask?>(null) }
    var imageAspect by remember { mutableStateOf(3f / 4f) }
    val recorder = remember { SessionRecorder(context.getExternalFilesDir(null)) }
    var recording by remember { mutableStateOf(false) }
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val prefs = remember { context.getSharedPreferences("phycam", Context.MODE_PRIVATE) }
    var voiceOn by remember { mutableStateOf(prefs.getBoolean(KEY_VOICE, true)) }
    var mode by remember {
        mutableStateOf(CoachMode.entries.firstOrNull { it.name == prefs.getString(KEY_MODE, null) } ?: CoachMode.FULL)
    }
    var pickedId by remember { mutableStateOf<String?>(null) }
    val suggestions = rankPoses(PoseLibrary.all, coverage).take(SUGGESTIONS)
    val template = PoseLibrary.all.firstOrNull { it.id == pickedId } ?: suggestions.first()
    val currentTemplate by rememberUpdatedState(template)
    var match by remember { mutableStateOf<PoseMatch?>(null) }
    var cueText by remember { mutableStateOf<String?>(null) }
    var front by remember { mutableStateOf(false) }
    LaunchedEffect(lut, personMask, front, imageAspect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val w = previewView.width.toFloat()
            val h = previewView.height.toFloat()
            // FIT_CENTER: where the camera image sits inside the view.
            val fw = minOf(w, h * imageAspect)
            val fh = fw / imageAspect
            val frame = RectF((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2)
            previewView.setRenderEffect(if (look == LookPreset.NATURAL) null else lookEffect(lut, personMask, frame, front))
        }
    }

    DisposableEffect(lifecycleOwner, front) {
        val executor = Executors.newSingleThreadExecutor()
        val sceneExecutor = Executors.newSingleThreadExecutor()
        // Load both models at once on their own threads; GPU compilation takes seconds on first start.
        val detector = lazy { PoseDetector(context) }
        val segmenter = lazy { SceneSegmenter(context) }
        executor.execute { detector.value }
        sceneExecutor.execute { segmenter.value }
        val sceneBusy = AtomicBoolean(false)
        val closed = AtomicBoolean(false)
        val matcher = PoseMatcher()
        val gate = CueGate()
        val tts = TextToSpeech(context) {}
        var lastSegmentNanos = 0L
        var lastPoseNanos = 0L
        var lastBodyNanos = System.nanoTime()
        // Android reports how hot the phone is; the models slow down as it rises.
        val thermal = AtomicInteger(0)
        val power = context.getSystemService(PowerManager::class.java)
        val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PowerManager.OnThermalStatusChangedListener { thermal.set(it) }.also {
                power.addThermalStatusListener(it)
            }
        } else {
            null
        }
        bindCamera(
            context, front, lifecycleOwner, previewView, executor,
            analyzer = { image ->
                image.use {
                    if (closed.get()) return@use
                    val start = System.nanoTime()
                    // With coaching off, the body only needs checking now and then.
                    val pace = analysisPace(thermal.get(), if (mode == CoachMode.OFF) Long.MAX_VALUE else start - lastBodyNanos)
                    if (start - lastPoseNanos < pace.poseNanos) return@use
                    lastPoseNanos = start
                    val upright = it.toUprightBitmap()
                    val result = detector.value.detect(upright, it.imageInfo.timestamp)
                    inferenceMs = (System.nanoTime() - start) / 1_000_000
                    if (result.pose != null) lastBodyNanos = start
                    heat = thermal.get()
                    // The scene changes slowly, so segment only now and then, never queueing frames.
                    if (!closed.get() && start - lastSegmentNanos > pace.sceneNanos && sceneBusy.compareAndSet(false, true)) {
                        lastSegmentNanos = start
                        try {
                            sceneExecutor.execute {
                                val sceneStart = System.nanoTime()
                                val segmentation = segmenter.value.segment(upright)
                                val ms = (System.nanoTime() - sceneStart) / 1_000_000
                                val personClass = segmentation.names.indexOf("person")
                                personMask = PersonMask.fromLabels(segmentation.labels, segmentation.width, personClass)
                                imageAspect = upright.width.toFloat() / upright.height
                                val shares = segmentation.coverage()
                                coverage = shares.associate { (name, share) -> name.substringBefore(',').trim() to share }
                                sceneInfo = "scene $ms ms: " + shares.take(4)
                                    .joinToString { (name, share) -> "${name.substringBefore(',')} ${(share * 100).toInt()}%" }
                                sceneBusy.set(false)
                            }
                        } catch (e: RejectedExecutionException) {
                            sceneBusy.set(false) // the screen is closing
                        }
                    }
                    detection = result
                    val pose = result.pose?.landmarks
                    val closeUp = pose != null && isCloseUp(pose)
                    val current = if (pose != null && !closeUp && mode == CoachMode.FULL) matcher.match(pose, currentTemplate.landmarks) else null
                    match = current
                    // One cue at a time: close-up tips, then crops at a joint, then the pose itself.
                    val cue = when {
                        pose == null || mode == CoachMode.OFF -> null
                        mode == CoachMode.SUBTLE -> edgeCuts(pose).firstOrNull()?.phrase()
                        closeUp -> closeUpTip(pose, result.imageWidth.toFloat() / result.imageHeight)
                        else -> edgeCuts(pose).firstOrNull()?.phrase()
                            ?: current?.corrections?.firstOrNull()?.phrase()
                            ?: if (current == null) STEP_BACK else null
                    }
                    cueText = cue
                    gate.update(cue, it.imageInfo.timestamp)?.let { words ->
                        if (voiceOn) tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, words)
                    }
                    recorder.write(SessionFrame(it.imageInfo.timestamp, sensors, result.pose))
                }
            },
            onBound = { boundCamera, boundCapture ->
                camera = boundCamera
                capture = boundCapture
            },
        )
        onDispose {
            closed.set(true)
            unbindCamera(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                power.removeThermalStatusListener(thermalListener)
            }
            // Close on the analysis thread so it never races a running detection.
            executor.execute {
                recorder.stop()
                if (detector.isInitialized()) detector.value.close()
            }
            sceneExecutor.execute { if (segmenter.isInitialized()) segmenter.value.close() }
            executor.shutdown()
            sceneExecutor.shutdown()
            tts.shutdown()
        }
    }

    // The screen stays portrait, so tell the still capture how the phone is really held;
    // otherwise photos taken in landscape come out sideways.
    DisposableEffect(capture) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                capture?.targetRotation = when (degrees) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        if (mode != CoachMode.OFF) {
            Overlay(
                detection = detection,
                target = template.landmarks.takeIf { mode == CoachMode.FULL },
                sensors = sensors,
                mirrored = front,
                showBody = mode == CoachMode.FULL,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (debuggable) {
            Text(
                text = "pose ${inferenceMs} ms, heat $heat\n$sceneInfo",
                color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(top = 48.dp, start = 16.dp),
            )
        }
        TextButton(
            onClick = {
                mode = CoachMode.entries[(mode.ordinal + 1) % CoachMode.entries.size]
                prefs.edit().putString(KEY_MODE, mode.name).apply()
                cueText = null
                match = null
            },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 132.dp, end = 8.dp),
        ) { Text(mode.label, color = Color.White) }
        TextButton(
            onClick = {
                voiceOn = !voiceOn
                prefs.edit().putBoolean(KEY_VOICE, voiceOn).apply()
            },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 84.dp, end = 8.dp)
                .semantics { contentDescription = if (voiceOn) "Turn voice off" else "Turn voice on" },
        ) { Text(if (voiceOn) "Voice on" else "Voice off", color = Color.White) }
        if (debuggable) {
            TextButton(
                onClick = {
                    if (recording) recorder.stop() else recorder.start()
                    recording = recorder.isRecording
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 8.dp),
            ) { Text(if (recording) "■ Stop" else "● Rec", color = if (recording) Color.Red else Color.White) }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val m = match
            val tip = cueText
            if (m != null || tip != null) {
                Text(
                    text = listOfNotNull(m?.let { "${template.name}: ${(it.score * 100).toInt()}%" }, tip).joinToString("\n"),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (mode == CoachMode.FULL) PosePicker(suggestions, selected = template.id) { pickedId = it }
            LookPicker(selected = look) { pickedLook = it }
            camera?.let { ZoomChips(it) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Shutter(enabled = capture != null) {
                    val chosen = look
                    capture?.saveToGallery(context) { uri ->
                        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            onCaptured(uri, chosen)
                        } else {
                            Toast.makeText(context, if (uri != null) "Saved" else "Couldn't save the photo", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                TextButton(
                    onClick = {
                        detection = null
                        match = null
                        cueText = null
                        front = !front
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)
                        .semantics { contentDescription = if (front) "Switch to back camera" else "Switch to selfie camera" },
                ) { Text(if (front) "Back" else "Selfie", color = Color.White) }
            }
        }
    }
}

@Composable
private fun LookPicker(selected: LookPreset, onPick: (LookPreset) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        for (preset in LookPreset.entries) {
            FilterChip(selected = preset == selected, onClick = { onPick(preset) }, label = { Text(preset.label) })
        }
    }
}

/** The best poses for this scene; the first is coached until another is tapped. */
@Composable
private fun PosePicker(poses: List<PoseTemplate>, selected: String, onPick: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        for (pose in poses) {
            FilterChip(selected = pose.id == selected, onClick = { onPick(pose.id) }, label = { Text(pose.name) })
        }
    }
}

/** One chip per lens step the camera supports; CameraX switches physical lenses as zoom crosses them. */
@Composable
private fun ZoomChips(camera: Camera) {
    val zoom = camera.cameraInfo.zoomState.observeAsState().value ?: return
    val steps = listOf(zoom.minZoomRatio, 1f, 2f, 5f)
        .filter { it in zoom.minZoomRatio..zoom.maxZoomRatio }
        .distinct()
    if (steps.size < 2) return
    var selected by remember(camera) { mutableFloatStateOf(1f) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (step in steps) {
            FilterChip(
                selected = step == selected,
                onClick = {
                    selected = step
                    camera.cameraControl.setZoomRatio(step)
                },
                label = { Text(if (step < 1f) "%.1fx".format(step) else "${step.toInt()}x") },
            )
        }
    }
}

@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .border(4.dp, Color.White, CircleShape)
            .padding(8.dp)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.Gray)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = "Take photo" },
    )
}
