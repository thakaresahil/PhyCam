package dev.phycam.feature.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.phycam.core.ui.Lang
import dev.phycam.core.ui.Prefs
import dev.phycam.core.ui.t
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val Accent = Color(0xFFFFB300)
private val Good = Color(0xFF4CAF50)

/** Coach levels as the camera stores them (its CoachMode names). */
private val levels = listOf(
    Triple("FULL", "Full", "Every step: where to stand, light, framing, pose and face."),
    Triple("SUBTLE", "Subtle", "Only framing warnings, for when you know what you want."),
    Triple("OFF", "Off", "A plain camera. Looks and light still work."),
)

/** First-run intro: what the app does, the camera permission, and how much coaching to start with. */
@Composable
fun OnboardingScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    fun next() = scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
    var level by remember { mutableStateOf(prefs.getString(Prefs.COACH_MODE, null) ?: "FULL") }
    var voice by remember { mutableStateOf(prefs.getBoolean(Prefs.VOICE, true)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }

    Column(modifier.fillMaxSize().background(Color(0xFF0A0A0A)).statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                when (page) {
                    0 -> {
                        CoachLoop()
                        Title(t("Better photos of people, coached live"))
                        Body(t("Point the camera at someone and PhyCam tells you, one step at a time, how to make the photo better."))
                    }
                    1 -> {
                        OnPhone()
                        Title(t("The camera"))
                        Body(t("PhyCam needs the camera to see the scene and coach you. Photos and analysis stay on this phone."))
                    }
                    else -> {
                        Title(t("How much coaching?"))
                        LevelTips(level)
                        for ((name, label, about) in levels) {
                            val on = name == level
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1D1D1D))
                                    .border(2.dp, if (on) Accent else Color.Transparent, RoundedCornerShape(14.dp))
                                    .selectable(on, role = Role.RadioButton) { level = name }.padding(14.dp),
                            ) {
                                Text(t(label), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(t(about), color = Color(0xFFBBBBBB), fontSize = 13.sp)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("Spoken tips"), color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Switch(voice, { voice = it })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("Language"), color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            for ((code, label) in listOf("en" to "English", "hi" to "हिन्दी")) {
                                val on = (code == "hi") == Lang.hindi
                                Text(
                                    label,
                                    color = if (on) Color.Black else Color.White,
                                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(16.dp))
                                        .background(if (on) Accent else Color(0xFF2A2A2A))
                                        .clickable { Lang.set(context, code) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { i ->
                Box(Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(if (i == pager.currentPage) Accent else Color(0xFF555555)))
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                when (pager.currentPage) {
                    1 -> if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) next() else launcher.launch(Manifest.permission.CAMERA)
                    2 -> {
                        prefs.edit().putString(Prefs.COACH_MODE, level).putBoolean(Prefs.VOICE, voice)
                            .putBoolean(Prefs.ONBOARDED, true).apply()
                        onDone()
                    }
                    else -> next()
                }
            }) { Text(t(listOf("Next", "Allow camera", "Start")[pager.currentPage])) }
        }
    }
}

/** The app's camera that talks, drawn inside a phone: the coaching happens on the phone itself. */
@Composable
private fun OnPhone() = Canvas(Modifier.size(width = 120.dp, height = 180.dp)) {
    val w = 3.dp.toPx()
    val u = size.width / 12
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w)
    drawRoundRect(Color(0xFF555555), topLeft = Offset(u, 0f), size = androidx.compose.ui.geometry.Size(10 * u, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.6f * u), style = stroke)
    val mid = Offset(size.width / 2, size.height / 2)
    drawRoundRect(Accent, topLeft = Offset(mid.x - 3.4f * u, mid.y - 2f * u), size = androidx.compose.ui.geometry.Size(6.8f * u, 4.6f * u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.8f * u), style = stroke)
    drawLine(Accent, Offset(mid.x - 1.4f * u, mid.y - 2f * u), Offset(mid.x - 0.8f * u, mid.y - 2.8f * u), w, StrokeCap.Round)
    drawLine(Accent, Offset(mid.x - 0.8f * u, mid.y - 2.8f * u), Offset(mid.x + 0.8f * u, mid.y - 2.8f * u), w, StrokeCap.Round)
    drawLine(Accent, Offset(mid.x + 0.8f * u, mid.y - 2.8f * u), Offset(mid.x + 1.4f * u, mid.y - 2f * u), w, StrokeCap.Round)
    drawCircle(Color.White, radius = 1.3f * u, center = Offset(mid.x, mid.y + 0.3f * u), style = stroke)
    // The coach's speech bubble on the camera's corner, as on the launcher icon.
    val bubble = Offset(mid.x + 3.4f * u, mid.y - 3.2f * u)
    drawCircle(Color(0xFF0A0A0A), radius = 1.7f * u, center = bubble)
    drawCircle(Good, radius = 1.4f * u, center = bubble)
    for (i in -1..1) drawCircle(Color.White, radius = 0.18f * u, center = Offset(bubble.x + i * 0.5f * u, bubble.y))
}

/** The tips each level would give on a typical shot, so the choice shows rather than tells. */
@Composable
private fun LevelTips(level: String) {
    val tips = when (level) {
        "FULL" -> listOf("Lower the phone a bit", "Don't crop at the knees", "Chin forward, then down")
        "SUBTLE" -> listOf("Don't crop at the knees")
        else -> emptyList()
    }
    // Fixed height, so the cards below do not jump when the level changes.
    Column(Modifier.height(84.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        for (tip in tips) {
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.6f)).border(1.dp, Color(0xFF333333), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Accent))
                Text("  " + t(tip), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

@Composable
private fun Body(text: String) = Text(text, color = Color(0xFFCCCCCC), fontSize = 15.sp, textAlign = TextAlign.Center)

/** A stick figure raising an arm while the cue pill coaches it, then turns green when it is there. */
@Composable
private fun CoachLoop() {
    val t by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart))
    val there = t > 0.6f
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.6f)).border(1.dp, Color(0xFF333333), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (there) Good else Accent))
            Text("  " + t(if (there) "Hold it" else "Raise your arm a little"), color = Color.White, fontSize = 13.sp)
        }
        Canvas(Modifier.size(width = 120.dp, height = 160.dp)) {
            val ink = if (there) Good else Color.White
            val w = 3.dp.toPx()
            val u = size.height / 10
            val cx = size.width / 2
            val neck = Offset(cx, 2.4f * u)
            val hip = Offset(cx, 5.6f * u)
            drawCircle(ink, radius = 0.9f * u, center = Offset(cx, 1.3f * u), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            drawLine(ink, neck, hip, w, StrokeCap.Round)
            drawLine(ink, hip, Offset(cx - 1.2f * u, 9.4f * u), w, StrokeCap.Round)
            drawLine(ink, hip, Offset(cx + 1.2f * u, 9.4f * u), w, StrokeCap.Round)
            val shoulder = Offset(cx, 3f * u)
            drawLine(ink, shoulder, Offset(cx - 1.6f * u, 5.4f * u), w, StrokeCap.Round)
            // The right arm swings from the side up to shoulder height, then holds.
            val angle = Math.toRadians(70.0 - 70.0 * (t / 0.6f).coerceAtMost(1f))
            drawLine(ink, shoulder, Offset(cx + 2.8f * u * cos(angle).toFloat(), shoulder.y + 2.8f * u * sin(angle).toFloat()), w, StrokeCap.Round)
        }
        Spacer(Modifier.height(4.dp))
    }
}
