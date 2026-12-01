package dev.phycam.feature.viewfinder

import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.camera.core.Camera
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Lut
import dev.phycam.core.camera.CaptureMode
import dev.phycam.core.look.Relight
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.ui.t
import dev.phycam.core.ui.UsageLog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one colour that means "the coach is talking". */
internal val Accent = Color(0xFFFFB300)
internal val Good = Color(0xFF4CAF50)
private val Chrome = Color(0xFF0A0A0A)
private val Card = Color(0xFF1D1D1D)

internal enum class TrayTab { POSE, LOOK, LIGHT }

// Material "volume up" / "volume off" outlines (Apache 2.0).
private val VolumeOn = icon("M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z")
private val VolumeOff = icon("M16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v2.21l2.45,2.45c0.03,-0.2 0.05,-0.41 0.05,-0.63zM19,12c0,0.94 -0.2,1.82 -0.54,2.64l1.51,1.51C20.63,14.91 21,13.5 21,12c0,-4.28 -2.99,-7.86 -7,-8.77v2.06c2.89,0.86 5,3.54 5,6.71zM4.27,3L3,4.27 7.73,9H3v6h4l5,5v-6.73l4.25,4.25c-0.67,0.52 -1.42,0.93 -2.25,1.18v2.06c1.38,-0.31 2.63,-0.95 3.69,-1.81L19.73,21 21,19.73l-9,-9L4.27,3zM12,4L9.91,6.09 12,8.18V4z")

// Material "cameraswitch" (Apache 2.0): a camera inside two turning arrows.
private val FlipCamera = icon("M16,7h-1l-1,-1h-4L9,7H8C6.9,7 6,7.9 6,9v6c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V9C18,7.9 17.1,7 16,7zM12,14c-1.1,0 -2,-0.9 -2,-2c0,-1.1 0.9,-2 2,-2s2,0.9 2,2C14,13.1 13.1,14 12,14zM8.57,0.51l4.48,4.48V2.04c4.72,0.47 8.48,4.23 8.95,8.95c0,0 2,0 2,0C23.34,3.02 15.49,-0.72 8.57,0.51zM10.95,21.96C6.23,21.49 2.47,17.73 2,13.01c0,0 -2,0 -2,0c0.66,7.97 8.51,11.71 15.43,10.48l-4.48,-4.48V21.96z")

private fun icon(pathData: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(addPathNodes(pathData), fill = SolidColor(Color.White))
    .build()

@Composable
private fun RoundIcon(image: ImageVector, description: String, tint: Color = Color.White, background: Color = Color.White.copy(alpha = 0.12f), onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(background).clickable(onClick = onClick).semantics { contentDescription = t(description) },
        contentAlignment = Alignment.Center,
    ) { Icon(image, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Settings, coach level and voice in the band above the photo, with the stage dots in the middle. */
@Composable
internal fun TopBar(
    mode: CoachMode,
    voiceOn: Boolean,
    stages: Map<Stage, StageStatus>,
    intro: Boolean,
    onIntroShown: () -> Unit,
    onSettings: () -> Unit,
    onMode: () -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Filled.Settings, "Settings", onClick = onSettings)
            Spacer(Modifier.weight(1f))
            // Coach level is one tap away: full (accent), subtle (white), off (dim).
            Row(
                Modifier.clip(RoundedCornerShape(20.dp)).background(if (mode == CoachMode.FULL) Accent else Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onMode).padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = t("${mode.label}, tap to change") },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val ink = if (mode == CoachMode.FULL) Color.Black else Color.White.copy(alpha = if (mode == CoachMode.OFF) 0.5f else 1f)
                Icon(Icons.Filled.Face, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                Text(t(mode.short), color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(10.dp))
            RoundIcon(if (voiceOn) VolumeOn else VolumeOff, if (voiceOn) "Turn voice off" else "Turn voice on", onClick = onVoice)
        }
        StageDots(stages, intro, onIntroShown, Modifier.align(Alignment.Center))
    }
}

/**
 * One dot per coaching stage that is on: amber while it is being coached, green once done, grey waiting.
 * With [intro], the first time dots show they explain themselves once.
 */
@Composable
internal fun StageDots(stages: Map<Stage, StageStatus>, intro: Boolean, onIntroShown: () -> Unit, modifier: Modifier = Modifier) {
    var tip by remember { mutableStateOf<String?>(null) }
    val showing = stages.values.any { it != StageStatus.OFF }
    LaunchedEffect(intro && showing) {
        if (intro && showing) {
            tip = INTRO_TIP
            onIntroShown()
        }
    }
    LaunchedEffect(tip) {
        if (tip != null) {
            delay(if (tip == INTRO_TIP) 6_000 else 2_000)
            tip = null
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            for ((stage, status) in stages) {
                if (status == StageStatus.OFF) continue
                val name = stage.name.lowercase().replaceFirstChar { it.uppercase() }
                val (color, size) = when (status) {
                    StageStatus.ACTIVE -> Accent to 9.dp
                    StageStatus.DONE -> Good to 7.dp
                    else -> Color(0xFF555555) to 7.dp
                }
                // A 12 dp slot leaves the 5 dp gap between 7 dp dots, and a taller tap area.
                Box(
                    Modifier.size(width = 12.dp, height = 22.dp).clickable { tip = "${t(stageLabel(stage))}: ${t(status.name.lowercase())}" }
                        .semantics { contentDescription = "${t(stageLabel(stage))} ${t(status.name.lowercase())}" },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(size).clip(CircleShape).background(color)) }
            }
        }
        // The step being coached, named, so the dots read as progress; "Ready" once every step is done.
        val on = stages.filterValues { it != StageStatus.OFF }
        val label = on.entries.firstOrNull { it.value == StageStatus.ACTIVE }?.key?.let(::stageLabel)
            ?: "Ready".takeIf { on.isNotEmpty() && on.values.all { it == StageStatus.DONE } }
        if (label != null) Text(t(label), color = if (label == "Ready") Good else Accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        tip?.let {
            Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, with(LocalDensity.current) { 34.dp.roundToPx() })) {
                Text(t(it), color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.75f)).clickable { tip = null }.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

private const val INTRO_TIP = "The coach goes step by step: place, light, frame, pose, face"

/** How the status line reads: the coach asking for something, all good, or plain information. */
internal enum class Tone(val color: Color) { COACH(Accent), GOOD(Good), INFO(Color(0xFFBBBBBB)) }

/** The single status line on the photo: an optional match score and at most one short message. */
@Composable
internal fun CuePill(score: Float?, cue: String?, tone: Tone, modifier: Modifier = Modifier) {
    if (score == null && cue == null) return
    Row(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.62f))
            .border(1.dp, tone.color.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(tone.color))
        if (score != null) Text("${(score * 100).toInt()}%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        // A new cue fades in, so a change is noticed without the line jumping; two lines fit the longer ones.
        if (cue != null) AnimatedContent(cue, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "cue") {
            Text(t(it), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Small note about the light: which side it comes from, and golden hour when it is near. */
@Composable
internal fun LightBadge(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = Color.White,
        fontSize = 11.sp,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Round zoom buttons for the lens steps the camera supports; CameraX switches lenses as zoom crosses them. */
@Composable
internal fun ZoomButtons(camera: Camera, hint: Float?, modifier: Modifier = Modifier) {
    val zoom = camera.cameraInfo.zoomState.observeAsState().value ?: return
    val steps = listOf(zoom.minZoomRatio, 1f, 2f, 5f).filter { it in zoom.minZoomRatio..zoom.maxZoomRatio }.distinct()
    if (steps.size < 2) return
    var selected by remember(camera) { mutableFloatStateOf(1f) }
    Row(
        modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (step in steps) {
            val on = step == selected
            // The coach's suggested lens gets an amber ring and label.
            val hinted = hint == step
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.9f) else Color.Transparent)
                    .border(2.dp, if (hinted) Accent else Color.Transparent, CircleShape)
                    .clickable {
                        selected = step
                        UsageLog.event("zoom", "to" to step, "hinted" to hinted)
                        camera.cameraControl.setZoomRatio(step)
                    },
                contentAlignment = Alignment.Center,
            ) {
                val label = if (step < 1f) ".%d".format((step * 10).toInt()) else "${step.toInt()}${if (on) "×" else ""}"
                Text(label, color = if (hinted) Accent else if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** Pose, Look and Light share one row of picture cards; only the chosen tab shows. */
@Composable
internal fun Tray(
    tab: TrayTab,
    onTab: (TrayTab) -> Unit,
    poses: List<PoseTemplate>,
    pose: String?,
    onPose: (String) -> Unit,
    onPrompt: () -> Unit,
    look: LookPreset,
    onLook: (LookPreset) -> Unit,
    light: Relight,
    onLight: (Relight) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (each in TrayTab.entries) {
                val on = each == tab
                // A 40 dp tall tab with an underline under the chosen one.
                Column(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { onTab(each) }.height(40.dp).padding(horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        t(each.name),
                        color = if (on) Accent else Color(0xFFAAAAAA),
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    )
                    Box(Modifier.padding(top = 4.dp).size(width = 18.dp, height = 2.dp).clip(RoundedCornerShape(1.dp)).background(if (on) Accent else Color.Transparent))
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                TrayTab.POSE -> {
                    // Prompt leads the row: a spoken action and a burst, for natural shots.
                    TrayCard("Prompt", false, onPrompt) { Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Accent, modifier = Modifier.size(28.dp)) }
                    poses.forEach { p ->
                        TrayCard(p.name, p.id == pose, { onPose(p.id) }) { StickFigure(p, if (p.id == pose) Color.White else Color(0xFFCCCCCC)) }
                    }
                }
                TrayTab.LOOK -> LookPreset.entries.forEach { l ->
                    TrayCard(l.label, l == look, { onLook(l) }) { LookSwatch(l) }
                }
                TrayTab.LIGHT -> Relight.entries.forEach { s ->
                    TrayCard(s.label, s == light, { onLight(s) }) { LightSwatch(s) }
                }
            }
        }
    }
}

@Composable
private fun TrayCard(label: String, selected: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Column(
        Modifier.size(width = 76.dp, height = 80.dp).clip(RoundedCornerShape(14.dp)).background(if (selected) Accent.copy(alpha = 0.14f) else Card)
            .border(2.dp, if (selected) Accent else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(4.dp)
            .semantics { contentDescription = t(label) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { picture() }
        // Two short lines, so names like "Foot on wall" are not cut off.
        Text(
            t(label), color = if (selected) Color.White else Color(0xFFCCCCCC), fontSize = 11.sp, lineHeight = 12.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

private val figureBones = listOf(
    BodyPart.LEFT_SHOULDER to BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_HIP to BodyPart.RIGHT_HIP,
    BodyPart.LEFT_SHOULDER to BodyPart.LEFT_HIP, BodyPart.RIGHT_SHOULDER to BodyPart.RIGHT_HIP,
    BodyPart.LEFT_SHOULDER to BodyPart.LEFT_ELBOW, BodyPart.LEFT_ELBOW to BodyPart.LEFT_WRIST,
    BodyPart.RIGHT_SHOULDER to BodyPart.RIGHT_ELBOW, BodyPart.RIGHT_ELBOW to BodyPart.RIGHT_WRIST,
    BodyPart.LEFT_HIP to BodyPart.LEFT_KNEE, BodyPart.LEFT_KNEE to BodyPart.LEFT_ANKLE,
    BodyPart.RIGHT_HIP to BodyPart.RIGHT_KNEE, BodyPart.RIGHT_KNEE to BodyPart.RIGHT_ANKLE,
)

/** The pose template itself, drawn small and fitted to the card. */
@Composable
private fun StickFigure(pose: PoseTemplate, color: Color) {
    Canvas(Modifier.size(36.dp)) {
        val points = figureBones.flatMap { listOf(it.first, it.second) } + BodyPart.NOSE
        // Templates are in 3:4 frame units; draw x at 3/4 scale so proportions hold.
        val xs = points.map { pose.landmarks[it.ordinal].x * 0.75f }
        val ys = points.map { pose.landmarks[it.ordinal].y }
        val span = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), 1e-3f)
        val scale = size.height * 0.9f / span
        val cx = (xs.max() + xs.min()) / 2
        val cy = (ys.max() + ys.min()) / 2
        fun at(part: BodyPart) = pose.landmarks[part.ordinal].let {
            Offset(center.x + (it.x * 0.75f - cx) * scale, center.y + (it.y - cy) * scale)
        }
        for ((a, b) in figureBones) drawLine(color, at(a), at(b), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color, radius = 2.5.dp.toPx(), center = at(BodyPart.NOSE))
    }
}

/** A sky-to-skin-to-shadow gradient run through the look, so each swatch shows what it does. */
@Composable
private fun LookSwatch(look: LookPreset) {
    val colors = remember(look) {
        val lut = Lut.of(look, size = 9)
        listOf(0xFF8DB4E2.toInt(), 0xFFD9A47F.toInt(), 0xFF4A3B30.toInt()).map { Color(lut.apply(it)) }
    }
    Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(colors)))
}

@Composable
private fun LightSwatch(light: Relight) {
    Canvas(Modifier.size(32.dp)) {
        val bg = when (light) {
            Relight.OFF, Relight.CONTOUR -> Color(0xFF6E6257)
            Relight.STUDIO -> Color(0xFF4A423B)
            Relight.HIGH_KEY_MONO -> Color.White
            else -> Color.Black
        }
        drawCircle(bg)
        val body = if (light.mono != null) Color(0xFF9A9A9A) else Color(0xFFE2B58F)
        drawCircle(body, radius = size.minDimension * 0.22f, center = Offset(center.x, center.y - size.height * 0.1f))
        if (light.puck) drawCircle(Color.White.copy(alpha = 0.8f), radius = 3.dp.toPx(), center = Offset(size.width * 0.2f, size.height * 0.25f))
        if (light == Relight.OFF) drawLine(Color.White.copy(alpha = 0.7f), Offset(4f, size.height - 4f), Offset(size.width - 4f, 4f), strokeWidth = 2.dp.toPx())
    }
}

/** Last photo, shutter with a ring that fills as the pose matches, and the camera flip. */
@Composable
internal fun ShutterRow(
    match: Float?,
    enabled: Boolean,
    onShutter: () -> Unit,
    onGallery: () -> Unit,
    front: Boolean,
    onFlip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        LastPhoto(onGallery)
        Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
            if (match != null) {
                Canvas(Modifier.size(88.dp)) {
                    drawArc(Good, startAngle = -90f, sweepAngle = 360f * match, useCenter = false, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            // The button sinks while pressed and ticks when it fires, like a real shutter.
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            val sink by animateFloatAsState(if (pressed) 0.88f else 1f, label = "shutter")
            val haptics = LocalHapticFeedback.current
            Box(
                Modifier.size(74.dp).border(4.dp, if (enabled) Color.White else Color.Gray, CircleShape).padding(7.dp).scale(sink).clip(CircleShape)
                    .background(if (enabled) Color.White else Color.Gray.copy(alpha = 0.5f))
                    .clickable(press, indication = null, enabled = enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShutter()
                    }
                    .semantics { contentDescription = t("Take photo") },
            )
        }
        RoundIcon(FlipCamera, if (front) "Switch to back camera" else "Switch to selfie camera", onClick = onFlip)
    }
}

/** Thumbnail of the newest PhyCam photo; tapping opens PhyCam's gallery. */
@Composable
private fun LastPhoto(onOpen: () -> Unit) {
    val context = LocalContext.current
    var latest by remember { mutableStateOf<Pair<Uri, ImageBitmap>?>(null) }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@LaunchedEffect
        latest = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID),
                    "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                    arrayOf("Pictures/PhyCam%"),
                    "${MediaStore.Images.Media.DATE_ADDED} DESC",
                )?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0).toString())
                    uri to context.contentResolver.loadThumbnail(uri, Size(160, 160), null).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val shot = latest
    Box(
        Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).border(2.dp, Color.White, RoundedCornerShape(10.dp)).background(Card)
            .clickable(enabled = shot != null, onClick = onOpen)
            .semantics { contentDescription = t("Photos") },
    ) {
        if (shot != null) Image(shot.second, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(46.dp))
    }
}

/** Coaching options that change rarely. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    mode: CoachMode,
    onMode: (CoachMode) -> Unit,
    stagesOn: Set<Stage>,
    onStage: (Stage, Boolean) -> Unit,
    voiceOn: Boolean,
    onVoice: (Boolean) -> Unit,
    language: String?,
    onLanguage: (String) -> Unit,
    onReplayIntro: () -> Unit,
    grid: Boolean,
    onGrid: (Boolean) -> Unit,
    autoCapture: Boolean,
    onAutoCapture: (Boolean) -> Unit,
    recording: Boolean?,
    onRecording: () -> Unit,
    onRecordPose: () -> Unit,
    perf: Boolean?,
    onPerf: (Boolean) -> Unit,
    deviceInfo: String?,
    captureMode: CaptureMode,
    onCaptureMode: (CaptureMode) -> Unit,
    usageLog: Boolean,
    onUsageLog: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF141414)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Section("Coaching", first = true)
            SettingRow("Coach") {
                SingleChoiceSegmentedButtonRow {
                    CoachMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = m == mode,
                            onClick = { onMode(m) },
                            shape = SegmentedButtonDefaults.itemShape(i, CoachMode.entries.size),
                        ) { Text(t(m.short), fontSize = 12.sp) }
                    }
                }
            }
            Text(t("Steps the coach checks"), color = Color(0xFF888888), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            for (stage in switchableStages) {
                SettingRow(stageLabel(stage)) { Switch(stage in stagesOn, { onStage(stage, it) }, enabled = mode != CoachMode.OFF) }
            }
            SettingRow("Auto-capture when matched") { Switch(autoCapture, onAutoCapture) }
            Section("Camera")
            SettingRow("Capture mode") {
                SingleChoiceSegmentedButtonRow {
                    CaptureMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = m == captureMode,
                            onClick = { onCaptureMode(m) },
                            shape = SegmentedButtonDefaults.itemShape(i, CaptureMode.entries.size),
                        ) { Text(t(m.label), fontSize = 12.sp) }
                    }
                }
            }
            SettingRow("Grid") { Switch(grid, onGrid) }
            Section("Voice and language")
            SettingRow("Voice cues") { Switch(voiceOn, onVoice) }
            SettingRow("Language") {
                SingleChoiceSegmentedButtonRow {
                    listOf("en" to "English", "hi" to "हिन्दी").forEachIndexed { i, (code, label) ->
                        SegmentedButton(selected = code == language, onClick = { onLanguage(code) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label, fontSize = 12.sp) }
                    }
                }
            }
            Section("Help")
            SettingRow("Replay intro") {
                Text(t("Show"), color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onReplayIntro).padding(horizontal = 12.dp, vertical = 8.dp))
            }
            Section("Testing")
            SettingRow("Usage log (taps, cues, heat; no photos)") { Switch(usageLog, onUsageLog) }
            if (perf != null) SettingRow("Performance readout (debug)") { Switch(perf, onPerf) }
            if (recording != null) {
                SettingRow("Record session (debug)") { Switch(recording, { onRecording() }) }
                SettingRow("Record pose, 5 s timer (debug)") {
                    Text(
                        if (recording) "Recording" else "Start",
                        color = if (recording) Color.Gray else Accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = !recording, onClick = onRecordPose).padding(8.dp),
                    )
                }
            }
            if (deviceInfo != null) Text("Camera (debug)\n$deviceInfo", color = Color(0xFFAAAAAA), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** A small amber heading over a group of settings. */
@Composable
private fun Section(title: String, first: Boolean = false) {
    Text(
        t(title).uppercase(),
        color = Accent,
        fontSize = 11.sp,
        letterSpacing = 1.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = if (first) 0.dp else 18.dp, bottom = 2.dp),
    )
}

private fun stageLabel(stage: Stage) = when (stage) {
    Stage.HOLD -> "Hold steady"
    Stage.PLACEMENT -> "Camera placement"
    Stage.LIGHT -> "Light"
    Stage.FRAMING -> "Framing"
    Stage.BODY -> "Pose"
    Stage.FACE -> "Face"
    Stage.EXPRESSION -> "Expression"
}

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t(label), color = Color(0xFFEEEEEE), fontSize = 14.sp, modifier = Modifier.weight(1f))
        control()
    }
}

internal val ChromeColor = Chrome
