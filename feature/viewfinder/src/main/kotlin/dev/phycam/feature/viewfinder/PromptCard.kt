package dev.phycam.feature.viewfinder

import dev.phycam.core.ui.t
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phycam.core.camera.BurstShot
import dev.phycam.core.coach.BurstFrame
import dev.phycam.core.model.FaceFrame
import dev.phycam.core.coach.PoseMatcher
import dev.phycam.core.coach.Prompt
import dev.phycam.core.coach.bodyPassRate
import dev.phycam.core.coach.focusBox
import dev.phycam.core.coach.laplacianVariance
import dev.phycam.core.coach.pickBest
import dev.phycam.core.model.Box as FrameBox
import dev.phycam.core.model.Landmark
import dev.phycam.core.perception.PoseDetection

internal const val BURST_SHOTS = 8

/** A running prompt: what was asked and how many of the burst's shots are taken. */
internal data class PromptRun(val prompt: Prompt, val shot: Int = 0)

/** The prompt at the top of the photo, with one segment per burst shot that fills as it is taken. */
@Composable
internal fun PromptCard(run: PromptRun, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(t("PROMPT"), color = Accent, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
        Text(t(run.prompt.screen), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(BURST_SHOTS) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (i < run.shot) Accent else Color.White.copy(alpha = 0.25f)))
            }
        }
    }
}

/**
 * Index of the burst shot to keep. Each is decoded at a quarter size, turned upright and run through
 * [detect]; it then scores on pose match ([template]) or, in free mode, the body rules, plus sharpness
 * and open eyes ([detectFace]).
 */
internal fun bestShot(
    shots: List<BurstShot>,
    template: List<Landmark>?,
    detect: (Bitmap, Long) -> PoseDetection,
    detectFace: (Bitmap, Long) -> FaceFrame?,
): Int {
    val matcher = PoseMatcher()
    val frames = shots.map { shot ->
        val small = BitmapFactory.decodeFile(shot.file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
        val upright = if (shot.rotationDegrees == 0) small else
            Bitmap.createBitmap(small, 0, 0, small.width, small.height, Matrix().apply { postRotate(shot.rotationDegrees.toFloat()) }, true)
        val aspect = upright.width.toFloat() / upright.height
        val pose = detect(upright, shot.timestampNanos).pose?.landmarks
        val match = pose?.let { if (template != null) matcher.match(it, template, aspect)?.score else bodyPassRate(it, aspect) }
        val box = pose?.let(::focusBox) ?: FrameBox(0.25f, 0.25f, 0.75f, 0.75f)
        val pixels = IntArray(upright.width * upright.height).also { upright.getPixels(it, 0, upright.width, 0, 0, upright.width, upright.height) }
        val eyesOpen = detectFace(upright, shot.timestampNanos)?.let { !it.blinking }
        BurstFrame(match, laplacianVariance(pixels, upright.width, upright.height, box), eyesOpen)
    }
    return pickBest(frames)
}
