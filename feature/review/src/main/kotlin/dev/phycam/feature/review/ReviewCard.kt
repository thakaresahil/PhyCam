package dev.phycam.feature.review

import dev.phycam.core.ui.t
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phycam.core.coach.ReviewNotes
import dev.phycam.core.gallery.loadPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val Accent = Color(0xFFFFB300)
private val Good = Color(0xFF4CAF50)

/**
 * The coach's notes on the shot, sliding up just after the photo shows; swipe down to hide. In Prompt
 * mode it also holds the burst, with [picked] outlined; tapping a frame calls [onPick].
 */
@RequiresApi(Build.VERSION_CODES.P)
@Composable
internal fun ReviewCard(notes: ReviewNotes?, burst: List<File>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    if ((notes == null || (notes.wentWell.isEmpty() && notes.tryNext == null)) && burst.isEmpty()) return
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(250)
        visible = true
    }
    AnimatedVisibility(visible, modifier, enter = slideInVertically(tween(250)) { it }, exit = slideOutVertically { it }) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xE6141414))
                .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy > 8) visible = false } }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF555555)))
            if (notes != null && notes.wentWell.isNotEmpty()) {
                Text(t("What went well"), color = Color(0xFFAAAAAA), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                for (line in notes.wentWell) Text("✓  ${t(line)}", color = Good, fontSize = 14.sp)
            }
            notes?.tryNext?.let {
                Text(t("Try next time"), color = Color(0xFFAAAAAA), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text(t(it), color = Accent, fontSize = 14.sp)
            }
            if (burst.isNotEmpty()) BurstStrip(burst, picked, onPick)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun BurstStrip(burst: List<File>, picked: Int, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    var thumbs by remember(burst) { mutableStateOf<List<Bitmap?>>(emptyList()) }
    LaunchedEffect(burst) {
        thumbs = withContext(Dispatchers.IO) { burst.map { runCatching { loadPhoto(context, Uri.fromFile(it), maxSide = THUMB_PX) }.getOrNull() } }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        burst.indices.forEach { i ->
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2A2A2A))
                    .border(2.dp, if (i == picked) Accent else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable { onPick(i) }
                    .semantics { contentDescription = t("Burst frame ${i + 1}${if (i == picked) ", chosen" else ""}") },
            ) {
                thumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.size(44.dp), contentScale = ContentScale.Crop) }
            }
        }
    }
}

private const val THUMB_PX = 132
