package dev.phycam.feature.viewfinder

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RectF
import android.media.AudioManager
import android.media.ToneGenerator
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phycam.core.camera.CaptureMode
import dev.phycam.core.camera.DarkScene
import dev.phycam.core.camera.DeviceProfile
import dev.phycam.core.camera.ExposureStats
import dev.phycam.core.camera.Shot
import dev.phycam.core.camera.chooseShot
import dev.phycam.core.camera.bindCamera
import dev.phycam.core.camera.unbindCamera
import dev.phycam.core.camera.saveToGallery
import dev.phycam.core.camera.lensState
import dev.phycam.core.camera.burst
import dev.phycam.core.camera.saveJpeg
import dev.phycam.core.coach.AutoShutter
import dev.phycam.core.coach.BodyMatchRule
import dev.phycam.core.coach.BodyRules
import dev.phycam.core.coach.findProp
import dev.phycam.core.coach.pickPrompt
import dev.phycam.core.coach.placeGhostOnProp
import dev.phycam.core.coach.Prop
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.phycam.core.coach.CoachEngine
import dev.phycam.core.coach.CoachInput
import dev.phycam.core.coach.CropRule
import dev.phycam.core.coach.FAST_BODY
import dev.phycam.core.coach.FaceRules
import dev.phycam.core.coach.FrameStats
import dev.phycam.core.coach.FramingRules
import dev.phycam.core.coach.HoldRule
import dev.phycam.core.coach.LightRules
import dev.phycam.core.coach.SceneGrid
import dev.phycam.core.gallery.PendingPhotos
import dev.phycam.core.coach.Edge
import dev.phycam.core.coach.aboveHead
import dev.phycam.core.coach.bodySpeed
import dev.phycam.core.coach.faceBox
import dev.phycam.core.coach.goldenHourNote
import dev.phycam.core.coach.headBox
import dev.phycam.core.coach.lightSide
import dev.phycam.core.coach.pattern
import dev.phycam.core.coach.sunPosition
import dev.phycam.core.camera.FaceMeter
import dev.phycam.core.camera.holdThirtyFps
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.FaceFrame
import dev.phycam.core.model.FaceLight
import dev.phycam.core.sensors.headingFlow
import dev.phycam.core.sensors.lastKnownLocation
import android.location.Location
import dev.phycam.core.coach.LookHysteresis
import dev.phycam.core.coach.PlacementRule
import dev.phycam.core.coach.analysisPace
import dev.phycam.core.coach.rankPoses
import dev.phycam.core.coach.suggestLook
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Lut
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.Relight
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.unit.sp
import dev.phycam.core.model.CoachState
import dev.phycam.core.model.LensState
import dev.phycam.core.model.Target
import dev.phycam.core.model.SensorState
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.phycam.core.model.SessionFrame
import dev.phycam.core.perception.PoseDetection
import dev.phycam.core.poselib.PoseLibrary
import dev.phycam.core.perception.toUprightBitmap
import dev.phycam.core.sensors.orientationFlow
import java.io.File
import dev.phycam.core.coach.ReviewNotes
import dev.phycam.core.perception.PerceptionHost
import dev.phycam.core.model.Hindi
import dev.phycam.core.ui.Lang
import dev.phycam.core.ui.Prefs
import dev.phycam.core.ui.UsageLog
import dev.phycam.core.ui.t
import kotlin.math.abs
import dev.phycam.core.model.Landmark
import java.util.Locale
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val SUGGESTIONS = 3
private const val KEY_STAGES = "stages"
private const val KEY_PERF = "perf_readout"
private const val KEY_DOTS_TIP = "dots_tip_shown"
private const val KEY_GRID = "grid"
private const val KEY_AUTO = "auto_capture"
private const val KEY_LOCATION_ASKED = "location_asked"
private const val KEY_CAPTURE = "capture_mode"
/** Eye spacing, as a share of frame width, from which the face is big enough for the face mesh. */
private const val FACE_MIN_EYES = 0.04f
/** Gyroscope speed (rad/s) under which the phone counts as held steady. */
private const val STEADY = 0.1f
private const val TIMER_MS = 5_000L
private const val PAUSE_HEAT = 4 // PowerManager.THERMAL_STATUS_CRITICAL
private const val WARM_HEAT = 3 // PowerManager.THERMAL_STATUS_SEVERE
private const val WARM_PAUSE_MS = 3 * 60_000L
private const val RESUME_HEAT = 2 // PowerManager.THERMAL_STATUS_MODERATE
private val HINDI = Locale.forLanguageTag("hi-IN")
private const val RECORD_POSE_MS = 5_000L

/** How much coaching to show: everything, only the level and crop warnings, or nothing. */
internal enum class CoachMode(val label: String, val short: String, val about: String) {
    FULL("Coach: full", "Full", "Full coaching: every step"),
    SUBTLE("Coach: subtle", "Subtle", "Subtle coaching: framing only"),
    OFF("Coach: off", "Off", "Coaching off"),
    ;

    /** Placement needs the back camera: the selfie camera's height is the arm's, not a choice. */
    fun stages(front: Boolean): Set<Stage> = when (this) {
        FULL -> Stage.entries.toSet() - if (front) setOf(Stage.PLACEMENT) else emptySet()
        SUBTLE -> setOf(Stage.FRAMING)
        OFF -> emptySet()
    }
}

/** Stages that have rules, each with its own switch in settings. */
internal val switchableStages = listOf(Stage.HOLD, Stage.PLACEMENT, Stage.LIGHT, Stage.FRAMING, Stage.BODY, Stage.FACE)

/** A photo just taken, for the review: the look and light it was shot with, the coach's notes and any Prompt burst. */
data class Captured(
    val uri: Uri,
    val look: LookPreset,
    val light: Relight,
    val notes: ReviewNotes,
    val burst: List<File> = emptyList(),
    val bestFrame: Int = 0,
)

private val requiredPermissions = buildList {
    add(Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

/** Camera screen: live preview with the level guide and the pose skeleton on top. */
@Composable
fun ViewfinderScreen(onCaptured: (Captured) -> Unit, onGallery: () -> Unit, onReplayIntro: () -> Unit, modifier: Modifier = Modifier) {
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
        CameraWithOverlay(onCaptured, onGallery, onReplayIntro, modifier)
    } else {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(t("PhyCam needs the camera to coach your photos."))
            Button(onClick = { launcher.launch(requiredPermissions.toTypedArray()) }) { Text(t("Allow camera")) }
        }
    }
}

@Composable
private fun CameraWithOverlay(onCaptured: (Captured) -> Unit, onGallery: () -> Unit, onReplayIntro: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensors by remember { context.orientationFlow() }
        .collectAsStateWithLifecycle(SensorState(rollDegrees = 0f, pitchDegrees = 90f))
    val heading by remember { context.headingFlow() }.collectAsStateWithLifecycle(null)
    var location by remember { mutableStateOf<Location?>(context.lastKnownLocation()) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) location = context.lastKnownLocation()
    }
    var face by remember { mutableStateOf<FaceFrame?>(null) }
    var faceLight by remember { mutableStateOf<FaceLight?>(null) }
    var sceneGrid by remember { mutableStateOf<SceneGrid?>(null) }
    var busyEdge by remember { mutableStateOf<Edge?>(null) }
    var detection by remember { mutableStateOf<PoseDetection?>(null) }
    var inferenceMs by remember { mutableStateOf(0L) }
    var sceneInfo by remember { mutableStateOf("") }
    var heat by remember { mutableStateOf(0) }
    // Coaching pauses at critical heat and comes back once the phone has cooled to moderate.
    var hot by remember { mutableStateOf(false) }
    var lens by remember { mutableStateOf<LensState?>(null) }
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
    var suggestedLook by remember { mutableStateOf(LookPreset.NATURAL) }
    val lookHold = remember { LookHysteresis() }
    val look = pickedLook ?: suggestedLook
    val lut = remember(look) { Lut.of(look) }
    var personMask by remember { mutableStateOf<PersonMask?>(null) }
    var imageAspect by remember { mutableStateOf(3f / 4f) }
    val recorder = remember { SessionRecorder(context.getExternalFilesDir(null)) }
    var recording by remember { mutableStateOf(false) }
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val prefs = remember { Prefs.of(context) }
    var voiceOn by remember { mutableStateOf(prefs.getBoolean(Prefs.VOICE, true)) }
    var mode by remember {
        mutableStateOf(CoachMode.entries.firstOrNull { it.name == prefs.getString(Prefs.COACH_MODE, null) } ?: CoachMode.FULL)
    }
    var stagesOn by remember {
        mutableStateOf(prefs.getStringSet(KEY_STAGES, null)?.mapNotNull { n -> Stage.entries.firstOrNull { it.name == n } }?.toSet() ?: Stage.entries.toSet())
    }
    var perfOn by remember { mutableStateOf(prefs.getBoolean(KEY_PERF, false)) }
    var dotsTip by remember { mutableStateOf(!prefs.getBoolean(KEY_DOTS_TIP, false)) }
    // Debug: time from a camera flip to the first frame the coach judges on the new camera.
    var flippedAt by remember { mutableStateOf(0L) }
    var switchMs by remember { mutableStateOf<Long?>(null) }
    // No pose chosen is free mode: the general body rules coach instead of a template.
    var pickedId by remember { mutableStateOf<String?>(null) }
    val suggestions = rankPoses(PoseLibrary.all, coverage).take(SUGGESTIONS)
    val template = PoseLibrary.all.firstOrNull { it.id == pickedId }
    val currentTemplate by rememberUpdatedState(template)
    // The chosen pose's prop in the last scene, keyed by template id, for the anchored ghost.
    var prop by remember { mutableStateOf<Pair<String, Prop>?>(null) }
    val tts = remember { TextToSpeech(context) {} }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }
    var voiceLocale by remember { mutableStateOf<Locale?>(null) }
    fun hindiVoice() = tts.isLanguageAvailable(HINDI) >= TextToSpeech.LANG_AVAILABLE
    // Hindi words need the hi-IN voice; without it the English cue is spoken instead.
    fun say(words: String, id: String) {
        if (!voiceOn) return
        val hindi = Lang.hindi && hindiVoice()
        val locale = if (hindi) HINDI else Locale.ENGLISH
        if (locale != voiceLocale) {
            tts.language = locale
            voiceLocale = locale
        }
        tts.speak(if (hindi) Hindi.of(words) else words, TextToSpeech.QUEUE_FLUSH, null, id)
    }
    // Pose detection for burst stills, run on the analysis thread; null while the camera is closed.
    var detectStill by remember { mutableStateOf<((Bitmap, Long) -> PoseDetection)?>(null) }
    var faceStill by remember { mutableStateOf<((Bitmap, Long) -> FaceFrame?)?>(null) }
    val bursting = remember { AtomicBoolean(false) }
    var promptRun by remember { mutableStateOf<PromptRun?>(null) }
    val scope = rememberCoroutineScope()
    var coach by remember { mutableStateOf<CoachState?>(null) }
    var front by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(TrayTab.POSE) }
    var light by remember { mutableStateOf(Relight.OFF) }
    var grid by remember { mutableStateOf(prefs.getBoolean(KEY_GRID, false)) }
    var autoCapture by remember { mutableStateOf(prefs.getBoolean(KEY_AUTO, false)) }
    var showSettings by remember { mutableStateOf(false) }
    var usageLogOn by remember { mutableStateOf(UsageLog.on) }
    var profile by remember { mutableStateOf<DeviceProfile?>(null) }
    LaunchedEffect(Unit) { profile = DeviceProfile.load(context) }
    var captureMode by remember {
        mutableStateOf(CaptureMode.entries.firstOrNull { it.name == prefs.getString(KEY_CAPTURE, null) } ?: CaptureMode.AUTO)
    }
    val exposure = remember { ExposureStats() }
    val darkScene = remember { DarkScene() }
    var dark by remember { mutableStateOf(false) }
    // While coaching is paused for heat, drop Fusion's zero-shutter-lag ring buffer too, so the phone can cool.
    val shot = chooseShot(captureMode, profile, front, dark).let { if (hot && it == Shot.FUSION) Shot.PLAIN else it }
    var fusionProgress by remember { mutableStateOf<Float?>(null) }
    val pendingPhotos by PendingPhotos.uris.collectAsStateWithLifecycle()

    // A short note in the status line, such as what a coach level does just after it is picked.
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2_500)
            notice = null
        }
    }
    val blink = remember { Animatable(0f) }

    fun changeMode(next: CoachMode) {
        mode = next
        notice = next.about
        UsageLog.event("coach_mode", "to" to next.name)
        prefs.edit().putString(Prefs.COACH_MODE, next.name).apply()
        coach = null
    }

    fun changeVoice(on: Boolean) {
        voiceOn = on
        UsageLog.event("voice", "on" to on)
        prefs.edit().putBoolean(Prefs.VOICE, on).apply()
    }

    fun notesNow() = ReviewNotes.from(coach, faceLight?.pattern())

    fun takePhoto() {
        scope.launch {
            blink.snapTo(0.55f)
            blink.animateTo(0f, tween(250))
        }
        val chosenLook = look
        val chosenLight = light
        val notes = notesNow()
        val cam = camera
        val cap = capture
        val started = System.nanoTime()
        fun ms() = (System.nanoTime() - started) / 1_000_000
        UsageLog.event(
            "shutter", "shot" to shot, "front" to front, "mode" to mode.name, "pose" to template?.id, "look" to chosenLook.name,
            "light" to chosenLight.name, "match" to coach?.matchScore?.let { "%.2f".format(it) }, "cue" to coach?.active?.key, "heat" to heat,
        )
        if (shot == Shot.FUSION && cam != null && cap != null) {
            if (fusionProgress != null || promptRun != null) return
            fusionProgress = 0f
            val scene = sceneGrid
            scope.launch {
                try {
                    bursting.set(true)
                    val uri = fusionShot(context, cap, scene) { p -> fusionProgress = p }
                    UsageLog.event("capture", "shot" to "FUSION", "saved" to (uri != null), "ms" to ms())
                    if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        onCaptured(Captured(uri, chosenLook, chosenLight, notes))
                    } else {
                        Toast.makeText(context, t(if (uri != null) "Saved" else "Couldn't save the photo"), Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    UsageLog.event("error", "where" to "fusion", "type" to e.javaClass.simpleName)
                    Toast.makeText(context, t("Couldn't take the photo"), Toast.LENGTH_SHORT).show()
                } finally {
                    bursting.set(false)
                    fusionProgress = null
                }
            }
            return
        }
        cap?.saveToGallery(context) { uri ->
            UsageLog.event("capture", "shot" to shot, "saved" to (uri != null), "ms" to ms())
            if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                onCaptured(Captured(uri, chosenLook, chosenLight, notes))
            } else {
                Toast.makeText(context, t(if (uri != null) "Saved" else "Couldn't save the photo"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    /** Speaks a scene-fitting prompt, shoots a burst during the action and keeps the best shot. */
    fun runPrompt() {
        val cap = capture ?: return
        val detect = detectStill ?: return
        val detectFace = faceStill ?: return
        if (promptRun != null) return
        val prompt = pickPrompt(coverage)
        val chosenLook = look
        val chosenLight = light
        val chosenTemplate = template?.landmarks
        val notes = notesNow()
        promptRun = PromptRun(prompt)
        UsageLog.event("prompt", "text" to prompt.screen, "pose" to template?.id)
        val started = System.nanoTime()
        say(prompt.spoken, "prompt")
        scope.launch {
            try {
                // shortcut: waits out the speech by its length (about 15 characters a second); use an utterance listener if it drifts.
                delay(prompt.spoken.length * 65L + 1_000)
                bursting.set(true)
                val shots = cap.burst(context, BURST_SHOTS) { n -> promptRun = promptRun?.copy(shot = n) }
                val best = withContext(Dispatchers.Default) { bestShot(shots, chosenTemplate, detect, detectFace) }
                val uri = withContext(Dispatchers.IO) { saveJpeg(context, shots[best].file) }
                UsageLog.event("capture", "shot" to "PROMPT_BURST", "frames" to shots.size, "best" to best, "saved" to (uri != null), "ms" to (System.nanoTime() - started) / 1_000_000)
                if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    onCaptured(Captured(uri, chosenLook, chosenLight, notes, shots.map { it.file }, best))
                } else {
                    Toast.makeText(context, t(if (uri != null) "Saved" else "Couldn't save the photo"), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                UsageLog.event("error", "where" to "burst", "type" to e.javaClass.simpleName)
                Toast.makeText(context, t("Couldn't take the burst"), Toast.LENGTH_SHORT).show()
            } finally {
                bursting.set(false)
                promptRun = null
            }
        }
    }

    /** Debug: after a 5 s self-timer, records a few seconds of one held pose, with a beep at each end. */
    fun recordPose() {
        if (recording) return
        recording = true
        scope.launch {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            try {
                delay(TIMER_MS)
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
                recorder.start()
                UsageLog.event("joints_recording", "on" to true, "seconds" to RECORD_POSE_MS / 1000)
                delay(RECORD_POSE_MS)
                recorder.stop()
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
                delay(500)
            } finally {
                recorder.stop()
                tone.release()
                recording = false
            }
        }
    }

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

    // Bind only once the device profile is known, so the first shot type is the right one.
    // shortcut: a change of shot (capture mode, or Auto's night switch on phones with extensions) rebinds and
    // restarts the models; split binding from model loading if that pause shows up in use.
    // Critical heat pauses coaching at once; severe heat after a few minutes, since it reaches critical
    // within about five on the vivo. It resumes only at moderate, so it does not flip on and off.
    LaunchedEffect(heat) {
        val pause = when {
            heat >= PAUSE_HEAT -> true
            heat == WARM_HEAT -> {
                if (!hot) delay(WARM_PAUSE_MS)
                true
            }
            heat <= RESUME_HEAT -> false
            else -> return@LaunchedEffect
        }
        // Pausing or resuming rebinds the camera, so let a burst or Fusion shot finish first.
        snapshotFlow { promptRun == null && fusionProgress == null }.first { it }
        if (pause != hot) UsageLog.event(if (pause) "coach_paused_heat" else "coach_resumed_heat", "heat" to heat)
        hot = pause
    }
    // No frames arrive while paused, so clear what the last one showed.
    LaunchedEffect(hot) {
        if (hot) {
            coach = null
            detection = null
            face = null
            faceLight = null
        }
    }
    if (profile != null) DisposableEffect(lifecycleOwner, front, shot, hot) {
        val boundFront = front
        // The models stay loaded app-wide on these two threads, so a camera flip does not reload them.
        val executor = PerceptionHost.poseThread
        val sceneExecutor = PerceptionHost.sceneThread
        PerceptionHost.warmUp()
        val sceneBusy = AtomicBoolean(false)
        val faceBusy = AtomicBoolean(false)
        var lastFaceNanos = 0L
        var meter: FaceMeter? = null
        var lastPose: Pair<Long, List<Landmark>>? = null
        var fixedFps = false
        val closed = AtomicBoolean(false)
        val engine = CoachEngine(listOf(HoldRule(), PlacementRule(), LightRules(), CropRule(), FramingRules(), BodyMatchRule(), BodyRules(), FaceRules()))
        fun detect(bitmap: Bitmap, nanos: Long) = PerceptionHost.detectPose(bitmap, nanos)
        detectStill = { bitmap, nanos -> executor.submit<PoseDetection> { detect(bitmap, nanos) }.get() }
        faceStill = { bitmap, nanos -> sceneExecutor.submit<FaceFrame?> { PerceptionHost.detectFace(bitmap, nanos) }.get() }
        var lastSegmentNanos = 0L
        var lastPoseNanos = 0L
        var lastBodyNanos = System.nanoTime()
        // Android reports how hot the phone is; the models slow down as it rises.
        val thermal = AtomicInteger(0)
        val power = context.getSystemService(PowerManager::class.java)
        val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PowerManager.OnThermalStatusChangedListener {
                thermal.set(it)
                heat = it
            }.also {
                power.addThermalStatusListener(it)
            }
        } else {
            null
        }
        bindCamera(
            context, front, shot, lifecycleOwner, previewView, executor,
            analyze = !hot,
            analyzer = { image ->
                image.use {
                    if (closed.get() || bursting.get()) return@use
                    val start = System.nanoTime()
                    // With coaching off, the body only needs checking now and then.
                    val pace = analysisPace(thermal.get(), if (mode == CoachMode.OFF) Long.MAX_VALUE else start - lastBodyNanos)
                    if (start - lastPoseNanos < pace.poseNanos) return@use
                    lastPoseNanos = start
                    val upright = it.toUprightBitmap()
                    if (captureMode == CaptureMode.AUTO && profile?.hasExtension(front, "NIGHT") == true) {
                        dark = darkScene.update(meanLuma(upright), exposure.exposureNanos)
                    }
                    val result = detect(upright, it.imageInfo.timestamp)
                    inferenceMs = (System.nanoTime() - start) / 1_000_000
                    if (result.pose != null) lastBodyNanos = start
                    heat = thermal.get()
                    val pose = result.pose?.landmarks
                    val eyes = pose?.let { p -> abs(p[BodyPart.LEFT_EYE.ordinal].x - p[BodyPart.RIGHT_EYE.ordinal].x) }
                    if (eyes == null || eyes < FACE_MIN_EYES || mode == CoachMode.OFF) {
                        face = null
                        faceLight = null
                    } else if (!closed.get() && start - lastFaceNanos > pace.faceNanos && faceBusy.compareAndSet(false, true)) {
                        lastFaceNanos = start
                        val ts = it.imageInfo.timestamp
                        val mask = personMask
                        try {
                            sceneExecutor.execute {
                                try {
                                    val found = PerceptionHost.detectFace(upright, ts)
                                    faceLight = found?.let { f -> FrameStats(upright.pixels(), upright.width, upright.height).faceLight(f, mask) }
                                    face = found
                                } finally {
                                    faceBusy.set(false)
                                }
                            }
                        } catch (e: RejectedExecutionException) {
                            faceBusy.set(false) // the screen is closing
                        }
                    }
                    // The scene changes slowly, so segment only now and then, never queueing frames.
                    if (!closed.get() && start - lastSegmentNanos > pace.sceneNanos && sceneBusy.compareAndSet(false, true)) {
                        lastSegmentNanos = start
                        try {
                            sceneExecutor.execute {
                                val sceneStart = System.nanoTime()
                                val segmentation = PerceptionHost.segmenter().segment(upright)
                                sceneGrid = SceneGrid(segmentation.width, segmentation.height, segmentation.labels, segmentation.names)
                                busyEdge = FrameStats(upright.pixels(), upright.width, upright.height).busyEdge()
                                val ms = (System.nanoTime() - sceneStart) / 1_000_000
                                val personClass = segmentation.names.indexOf("person")
                                personMask = PersonMask.fromLabels(segmentation.labels, segmentation.width, personClass)
                                imageAspect = upright.width.toFloat() / upright.height
                                val shares = segmentation.coverage()
                                coverage = shares.associate { (name, share) -> name.substringBefore(',').trim() to share }
                                prop = currentTemplate?.let { t ->
                                    val anchor = t.anchor ?: return@let null
                                    val wanted = setOf(anchor.prop) + t.tags
                                    val classes = segmentation.names.indices.filter { i -> segmentation.names[i].substringBefore(',').trim() in wanted }.toSet()
                                    findProp(segmentation.labels, segmentation.width, segmentation.height, classes)?.let { box -> t.id to box }
                                }
                                suggestedLook = lookHold.update(suggestLook(coverage))
                                sceneInfo = "scene $ms ms: " + shares.take(4)
                                    .joinToString { (name, share) -> "${name.substringBefore(',')} ${(share * 100).toInt()}%" }
                                sceneBusy.set(false)
                            }
                        } catch (e: RejectedExecutionException) {
                            sceneBusy.set(false) // the screen is closing
                        }
                    }
                    detection = result
                    lens = camera?.lensState(front)
                    val stages = mode.stages(front) intersect stagesOn
                    val currentFace = face
                    val head = pose?.let { p -> headBox(p, upright.width.toFloat() / upright.height) }
                    val line = if (head != null && Stage.FRAMING in stages && !front) {
                        FrameStats(upright.pixels(), upright.width, upright.height).verticalLine(aboveHead(head))
                    } else {
                        null
                    }
                    val here = location
                    val cam = camera
                    if (cam != null) {
                        val m = meter ?: FaceMeter(cam).also { m -> meter = m }
                        val box = currentFace?.let(::faceBox)
                        m.update(box?.let { b -> (b.left + b.right) / 2 }, box?.let { b -> (b.top + b.bottom) / 2 }, it.imageInfo.rotationDegrees, faceLight?.clipped ?: 0f, start)
                        // A moving subject gets short exposures; let go at half the speed so it does not flap.
                        // Not for selfies or a shaking phone: there the frame moves with the phone, and switching
                        // the frame rate back and forth made the selfie preview stutter.
                        val speed = lastPose?.let { (t, p) -> pose?.let { now -> bodySpeed(p, now, upright.width.toFloat() / upright.height, it.imageInfo.timestamp - t) } }
                        val fast = !front && sensors.shake < STEADY && speed != null && (speed > FAST_BODY || (fixedFps && speed > FAST_BODY / 2))
                        if (fast != fixedFps) {
                            fixedFps = fast
                            cam.holdThirtyFps(fast, exposure.takeIf { profile?.manualSensor == true })
                        }
                    }
                    lastPose = pose?.let { p -> it.imageInfo.timestamp to p }
                    val state = engine.update(
                        CoachInput(
                            pose = pose,
                            imageWidth = result.imageWidth,
                            imageHeight = result.imageHeight,
                            sensors = sensors,
                            lens = lens,
                            template = currentTemplate?.landmarks,
                            enabledStages = stages,
                            nowNanos = it.imageInfo.timestamp,
                            face = currentFace,
                            light = faceLight,
                            scene = sceneGrid,
                            busyEdge = busyEdge,
                            lineAboveHead = line,
                            sun = here?.let { l -> sunPosition(l.latitude, l.longitude, System.currentTimeMillis()) },
                            heading = heading,
                        ),
                    )
                    coach = state
                    // Frames from the old camera can still arrive just after a flip; only time the new one's.
                    if (switchMs == null && flippedAt != 0L && boundFront == front) switchMs = (System.nanoTime() - flippedAt) / 1_000_000
                    state.speak?.let { words -> say(words, words) }
                    recorder.write(SessionFrame(it.imageInfo.timestamp, sensors, result.pose))
                }
            },
            stats = exposure,
            onBound = { boundCamera, boundCapture ->
                camera = boundCamera
                capture = boundCapture
            },
        )
        onDispose {
            closed.set(true)
            detectStill = null
            faceStill = null
            unbindCamera(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                power.removeThermalStatusListener(thermalListener)
            }
            // On the analysis thread so it never races a frame still being written.
            executor.execute { recorder.stop() }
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

    // Asked once, the first time the light stage sees an outdoor scene.
    val outdoors = sceneGrid?.outdoors == true
    LaunchedEffect(outdoors) {
        if (outdoors && location == null && Stage.LIGHT in mode.stages(front) && Stage.LIGHT in stagesOn && !prefs.getBoolean(KEY_LOCATION_ASKED, false)) {
            prefs.edit().putBoolean(KEY_LOCATION_ASKED, true).apply()
            locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
    var golden by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(location) {
        val l = location ?: return@LaunchedEffect
        while (true) {
            golden = goldenHourNote(l.latitude, l.longitude, System.currentTimeMillis())
            delay(30_000)
        }
    }
    // The preview is mirrored for selfies, so the lit side flips with it.
    val side = faceLight?.lightSide()?.let { if (front) (if (it == Edge.LEFT) "right" else "left") else it.name.lowercase() }
    // With coaching on, say so when nobody is in frame (after a moment, so a missed frame does not flash it)
    // and when every step is done, so it is clear the coach is waiting, or happy.
    val personNow = detection?.pose != null
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(personNow, hot, mode) {
        searching = false
        if (!personNow && !hot && mode != CoachMode.OFF) {
            delay(1_500)
            searching = true
        }
    }
    val ready = personNow && coach?.let { c ->
        val on = c.stages.values.filter { it != StageStatus.OFF }
        c.active == null && on.isNotEmpty() && on.all { it == StageStatus.DONE }
    } == true
    val lightNote = listOfNotNull(side?.let { t("Light from $it") }, golden?.let(::t)).joinToString(" · ").ifEmpty { null }
        .takeIf { mode == CoachMode.FULL }

    Column(modifier.fillMaxSize().background(ChromeColor).statusBarsPadding().navigationBarsPadding()) {
        TopBar(
            mode = mode,
            voiceOn = voiceOn,
            stages = coach?.stages.orEmpty(),
            intro = dotsTip,
            onIntroShown = {
                dotsTip = false
                prefs.edit().putBoolean(KEY_DOTS_TIP, true).apply()
            },
            onSettings = {
                UsageLog.event("settings", "open" to true)
                showSettings = true
            },
            onMode = { changeMode(CoachMode.entries[(mode.ordinal + 1) % CoachMode.entries.size]) },
            onVoice = { changeVoice(!voiceOn) },
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            val propGhost = template?.anchor?.let { anchor ->
                prop?.takeIf { it.first == template.id }?.let { placeGhostOnProp(template.landmarks, anchor, it.second, detection?.pose?.landmarks, imageAspect) }
            }
            Overlay(
                detection = detection,
                target = template?.landmarks.takeIf { mode == CoachMode.FULL },
                propGhost = propGhost.takeIf { mode == CoachMode.FULL },
                sensors = { sensors },
                mirrored = front,
                aspect = imageAspect,
                showBody = mode == CoachMode.FULL,
                showGuides = mode != CoachMode.OFF,
                showGrid = grid,
                modifier = Modifier.fillMaxSize(),
            )
            Targets(coach, imageAspect, front, Modifier.fillMaxSize())
            // A short dark blink over the preview when the shutter fires (dark, so a selfie face is not lit by it).
            if (blink.value > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = blink.value)))
            // Everything the coach says sits in one column at the top: the status line, then the light note.
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 12.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val run = promptRun
                if (run != null) {
                    PromptCard(run)
                } else {
                    val (status, tone) = when {
                        hot -> "Phone warm, coaching paused" to Tone.COACH
                        fusionProgress != null -> "Hold still" to Tone.COACH
                        notice != null -> notice to Tone.INFO
                        coach?.active != null -> coach?.active?.cue to Tone.COACH
                        searching -> "Point at a person to start" to Tone.INFO
                        ready -> "Looks good, take the photo" to Tone.GOOD
                        else -> null to Tone.GOOD
                    }
                    CuePill(score = coach?.matchScore.takeIf { !hot }, cue = status, tone = tone)
                }
                LightBadge(lightNote)
            }
            camera?.let {
                val hint = (coach?.active?.target as? Target.LensHint)?.zoom
                ZoomButtons(it, hint, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
            }
            if (debuggable && perfOn) {
                Text(
                    text = switchMs?.let { "switch $it ms, " }.orEmpty() + "pose ${inferenceMs} ms, heat $heat, pitch ${sensors.pitchDegrees.toInt()}°, shake ${"%.2f".format(sensors.shake)}" +
                        face?.let { f -> "\nface yaw ${f.yaw.toInt()}° pitch ${f.pitch.toInt()}° roll ${f.roll.toInt()}°" }.orEmpty() +
                        faceLight?.let { l -> ", light ${l.pattern().name.lowercase()}" }.orEmpty() +
                        heading?.let { h -> ", heading ${h.toInt()}°" }.orEmpty() +
                        lens?.let { l -> ", f ${l.focalMm} mm ${l.sensorWidthMm}×${l.sensorHeightMm} mm ${l.eq35.toInt()} mm-eq" }.orEmpty() +
                        "\n$sceneInfo",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 60.dp),
                )
            }
        }
        Tray(
            tab = tab,
            onTab = {
                UsageLog.event("tray_tab", "to" to it.name)
                tab = it
            },
            poses = suggestions,
            pose = template?.id,
            onPose = {
                pickedId = if (pickedId == it) null else it
                UsageLog.event("pose", "picked" to pickedId)
            },
            onPrompt = ::runPrompt,
            look = look,
            onLook = {
                UsageLog.event("look", "picked" to it.name)
                pickedLook = it
            },
            light = light,
            onLight = {
                UsageLog.event("light", "picked" to it.name)
                light = it
            },
            modifier = Modifier.padding(top = 14.dp),
        )
        ShutterRow(
            match = fusionProgress ?: coach?.matchScore,
            // One Fusion merge at a time: each holds about 250 MB until it is done.
            enabled = capture != null && promptRun == null && fusionProgress == null && pendingPhotos.isEmpty(),
            onShutter = ::takePhoto,
            onGallery = {
                UsageLog.event("tap", "target" to "photos")
                onGallery()
            },
            front = front,
            onFlip = {
                UsageLog.event("flip", "to" to if (front) "back" else "front")
                detection = null
                coach = null
                flippedAt = System.nanoTime()
                switchMs = null
                front = !front
            },
            modifier = Modifier.padding(vertical = 18.dp),
        )
    }

    if (showSettings) {
        SettingsSheet(
            mode = mode,
            onMode = ::changeMode,
            stagesOn = stagesOn,
            onStage = { stage, on ->
                stagesOn = if (on) stagesOn + stage else stagesOn - stage
                UsageLog.event("setting", "stage" to stage.name, "on" to on)
                prefs.edit().putStringSet(KEY_STAGES, stagesOn.map { it.name }.toSet()).apply()
                coach = null
            },
            voiceOn = voiceOn,
            onVoice = ::changeVoice,
            language = if (Lang.hindi) "hi" else "en",
            onLanguage = {
                Lang.set(context, it)
                UsageLog.event("setting", "language" to it)
                if (Lang.hindi && !hindiVoice()) Toast.makeText(context, t("Hindi voice not installed, speaking English"), Toast.LENGTH_LONG).show()
            },
            onReplayIntro = {
                showSettings = false
                onReplayIntro()
            },
            grid = grid,
            onGrid = {
                grid = it
                UsageLog.event("setting", "grid" to it)
                prefs.edit().putBoolean(KEY_GRID, it).apply()
            },
            autoCapture = autoCapture,
            onAutoCapture = {
                autoCapture = it
                UsageLog.event("setting", "auto_capture" to it)
                prefs.edit().putBoolean(KEY_AUTO, it).apply()
            },
            recording = recording.takeIf { debuggable },
            onRecording = {
                if (recording) recorder.stop() else recorder.start()
                recording = recorder.isRecording
                UsageLog.event("joints_recording", "on" to recording)
            },
            onRecordPose = ::recordPose,
            perf = perfOn.takeIf { debuggable },
            onPerf = {
                perfOn = it
                prefs.edit().putBoolean(KEY_PERF, it).apply()
            },
            deviceInfo = profile?.describe()?.let { "$it\nshot $shot" }?.takeIf { debuggable },
            captureMode = captureMode,
            onCaptureMode = {
                captureMode = it
                UsageLog.event("setting", "capture_mode" to it.name)
                prefs.edit().putString(KEY_CAPTURE, it.name).apply()
            },
            usageLog = usageLogOn,
            onUsageLog = {
                UsageLog.event("setting", "usage_log" to it)
                UsageLog.set(context, it)
                usageLogOn = it
            },
            onDismiss = {
                UsageLog.event("settings", "open" to false)
                showSettings = false
            },
        )
    }

    // A haptic tick each time another stage locks.
    val haptics = LocalHapticFeedback.current
    var lockedCount by remember { mutableIntStateOf(0) }
    val nowLocked = coach?.stages?.count { it.value == StageStatus.DONE } ?: 0
    LaunchedEffect(nowLocked) {
        if (nowLocked != lockedCount) UsageLog.event("stages_done", "count" to nowLocked, "of" to coach?.stages?.count { it.value != StageStatus.OFF })
        if (nowLocked > lockedCount) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        lockedCount = nowLocked
    }

    // The cue on screen, logged as it changes (its key and English words).
    val cueKey = if (hot) "heat.paused" else coach?.active?.key
    LaunchedEffect(cueKey) {
        UsageLog.event("cue", "key" to (cueKey ?: "none"), "stage" to coach?.active?.stage, "text" to coach?.active?.cue?.takeIf { !hot })
    }
    LaunchedEffect(heat) { UsageLog.event("heat", "level" to heat) }
    LaunchedEffect(switchMs) { switchMs?.let { UsageLog.event("flip_time", "ms" to it) } }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            UsageLog.event("perf", "pose_ms" to inferenceMs, "heat" to heat, "coaching" to !hot, "mode" to mode.name, "front" to front)
        }
    }

    // Auto-capture: one photo per well-held pose.
    val shutter = remember { AutoShutter() }
    LaunchedEffect(coach) {
        val score = coach?.matchScore.takeIf { autoCapture && mode == CoachMode.FULL && promptRun == null }
        if (shutter.update(score, System.nanoTime(), face?.blinking == true)) {
            UsageLog.event("auto_capture")
            takePhoto()
        }
    }
}

/** Mean luma (0 to 255) of every 8th pixel each way. */
private fun meanLuma(b: Bitmap): Float {
    var sum = 0f
    var n = 0
    for (y in 0 until b.height step 8) for (x in 0 until b.width step 8) {
        val p = b.getPixel(x, y)
        sum += 0.299f * (p shr 16 and 0xFF) + 0.587f * (p shr 8 and 0xFF) + 0.114f * (p and 0xFF)
        n++
    }
    return if (n == 0) 0f else sum / n
}

private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
