package dev.phycam.feature.viewfinder

import dev.phycam.core.ui.t
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phycam.core.model.CoachState
import dev.phycam.core.model.Target
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Placement targets on the photo: the height bar (lens now against where it should be) and the
 * distance frame (where the body would sit at the right distance).
 */
@Composable
internal fun Targets(coach: CoachState?, aspect: Float, mirrored: Boolean, modifier: Modifier) {
    val bar = coach?.stageFindings?.firstNotNullOfOrNull { it.target as? Target.HeightBar }
    val frame = coach?.active?.target as? Target.DistanceFrame

    // Once the height is right the bar turns green, then fades after 600 ms.
    var shownBar by remember { mutableStateOf<Target.HeightBar?>(null) }
    var done by remember { mutableStateOf(false) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(bar) {
        if (bar != null) {
            shownBar = bar
            done = false
            fade.snapTo(1f)
        } else if (shownBar != null) {
            done = true
            delay(600)
            fade.animateTo(0f, tween(300))
            shownBar = null
        }
    }
    val nowY by animateFloatAsState(shownBar?.nowY ?: 0f, tween(150), label = "lens now")
    val measurer = rememberTextMeasurer()

    Canvas(modifier) {
        val f = Frame(this, aspect, mirrored)
        shownBar?.let { b ->
            val want = if (done) Good else Accent
            val now = if (done) Good else Color.White
            val alpha = fade.value
            val wantY = f.top + b.wantY * f.height
            val tickY = f.top + nowY.coerceIn(0f, 1f) * f.height
            drawRect(want.copy(alpha = alpha), Offset(f.left, wantY - 2.dp.toPx()), Size(16.dp.toPx(), 4.dp.toPx()))
            drawRect(now.copy(alpha = alpha), Offset(f.left, tickY - 1.5.dp.toPx()), Size(12.dp.toPx(), 3.dp.toPx()))
            val style = TextStyle(fontSize = 11.sp)
            drawText(measurer, t(b.label), Offset(f.left + 20.dp.toPx(), wantY - 8.dp.toPx()), style.copy(color = want.copy(alpha = alpha)))
            drawText(measurer, t("lens now"), Offset(f.left + 16.dp.toPx(), tickY - 8.dp.toPx()), style.copy(color = now.copy(alpha = alpha)))
        }
        frame?.let { t ->
            val a = f.point(t.box.left, t.box.top)
            val b = f.point(t.box.right, t.box.bottom)
            drawRoundRect(
                Accent,
                topLeft = Offset(minOf(a.x, b.x), a.y),
                size = Size(abs(b.x - a.x), b.y - a.y),
                cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
            )
        }
    }
}
