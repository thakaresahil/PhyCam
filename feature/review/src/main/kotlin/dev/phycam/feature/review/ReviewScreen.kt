package dev.phycam.feature.review

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.phycam.core.gallery.editPixels
import dev.phycam.core.gallery.loadPhoto
import dev.phycam.core.gallery.saveEditedCopy
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Lut
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.StudioLight
import dev.phycam.core.look.applyProtected
import dev.phycam.core.perception.PersonSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * After the shot: try studio lights on the photo with the chosen [look], then Done saves an edited copy
 * (light first, then the look) next to the untouched original.
 */
@RequiresApi(Build.VERSION_CODES.P)
@Composable
fun ReviewScreen(photo: Uri, look: LookPreset, initialLight: StudioLight, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lut = remember(look) { Lut.of(look) }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var mask by remember { mutableStateOf<PersonMask?>(null) }
    var light by remember { mutableStateOf(initialLight) }
    var lightAt by remember { mutableStateOf(Offset(0.25f, 0.3f)) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }

    BackHandler(enabled = !saving, onBack = onDone)

    LaunchedEffect(photo) {
        withContext(Dispatchers.Default) {
            val bitmap = loadPhoto(context, photo, maxSide = PREVIEW_SIDE)
            base = bitmap
            mask = PersonSegmenter(context).use { it.mask(bitmap) }
        }
    }
    LaunchedEffect(base, mask, light, lightAt) {
        val b = base ?: return@LaunchedEffect
        val m = mask ?: return@LaunchedEffect
        shown = withContext(Dispatchers.Default) {
            b.copy(Bitmap.Config.ARGB_8888, true).apply { editPixels(edit(light, lightAt, lut, m)) }
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        val image = shown ?: base
        if (image != null) {
            Image(
                image.asImageBitmap(),
                contentDescription = "Photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().pointerInput(image, light) {
                    if (light != StudioLight.SIDE) return@pointerInput
                    // Where the photo sits inside the box (ContentScale.Fit), to turn a touch into photo coordinates.
                    fun place(p: Offset) {
                        val scale = minOf(size.width / image.width.toFloat(), size.height / image.height.toFloat())
                        val left = (size.width - image.width * scale) / 2
                        val top = (size.height - image.height * scale) / 2
                        lightAt = Offset(
                            ((p.x - left) / (image.width * scale)).coerceIn(0f, 1f),
                            ((p.y - top) / (image.height * scale)).coerceIn(0f, 1f),
                        )
                    }
                    detectDragGestures(onDragStart = ::place) { change, _ -> place(change.position) }
                },
            )
        }
        if (shown == null || saving) CircularProgressIndicator(Modifier.align(Alignment.Center))
        if (light == StudioLight.SIDE) {
            Text(
                "Drag on the photo to move the light",
                color = Color.White,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                for (option in StudioLight.entries) {
                    FilterChip(selected = option == light, onClick = { light = option }, label = { Text(option.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDone, enabled = !saving, modifier = Modifier.weight(1f)) { Text("Keep original") }
                Button(
                    enabled = !saving && mask != null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (light == StudioLight.OFF && look == LookPreset.NATURAL) return@Button onDone()
                        val m = mask ?: return@Button
                        saving = true
                        scope.launch {
                            val copy = withContext(Dispatchers.Default) {
                                saveEditedCopy(context, photo, suffix(light, look), edit(light, lightAt, lut, m))
                            }
                            Toast.makeText(context, if (copy != null) "Saved" else "Couldn't save the edited copy", Toast.LENGTH_SHORT).show()
                            onDone()
                        }
                    },
                ) { Text("Save") }
            }
        }
    }
}

/** Light first, then the look, keeping skin inside the person natural. */
private fun edit(light: StudioLight, lightAt: Offset, lut: Lut, mask: PersonMask) = { argb: Int, u: Float, v: Float ->
    val person = mask.at(u, v)
    lut.applyProtected(light.apply(argb, person, u, v, lightAt.x, lightAt.y), person)
}

private fun suffix(light: StudioLight, look: LookPreset) =
    listOf(light.takeIf { it != StudioLight.OFF }?.name, look.takeIf { it != LookPreset.NATURAL }?.name)
        .filterNotNull().joinToString("_").lowercase()

private const val PREVIEW_SIDE = 1440
