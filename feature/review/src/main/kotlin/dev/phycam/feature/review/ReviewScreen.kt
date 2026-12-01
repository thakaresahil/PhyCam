package dev.phycam.feature.review

import dev.phycam.core.ui.t
import dev.phycam.core.ui.UsageLog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.layout.Spacer
import android.content.Intent
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.phycam.core.gallery.PendingPhotos
import dev.phycam.core.gallery.EditRecipe
import dev.phycam.core.coach.ReviewNotes
import java.io.File
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableIntStateOf
import dev.phycam.core.gallery.editPixels
import dev.phycam.core.gallery.loadPhoto
import dev.phycam.core.gallery.saveEditedCopy
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Lut
import dev.phycam.core.look.Relight
import dev.phycam.core.look.RelightMaps
import dev.phycam.core.look.Relighter
import dev.phycam.core.perception.FaceMesh
import dev.phycam.core.perception.MultiClassSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * After the shot: try light recipes on the photo with the chosen [look], drag the light puck and set the
 * strength; Save writes an edited copy (relight, then the look) next to the untouched original, with
 * its recipe. [edit] reopens an earlier edit of [photo] (always the original). After a live shot,
 * [notes] and the Prompt [burst] (with the frame saved as [photo] at [bestFrame]) show on a card.
 */
@RequiresApi(Build.VERSION_CODES.P)
@Composable
fun ReviewScreen(
    photo: Uri,
    look: LookPreset,
    initialLight: Relight,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    notes: ReviewNotes? = null,
    burst: List<File> = emptyList(),
    bestFrame: Int = 0,
    edit: EditRecipe? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lut = remember(look) { Lut.of(look) }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var maps by remember { mutableStateOf<RelightMaps?>(null) }
    var recipe by remember { mutableStateOf(initialLight) }
    var puck by remember { mutableStateOf(Offset.Zero) }
    var strength by remember { mutableFloatStateOf(edit?.strength ?: Relight.DEFAULT_STRENGTH) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var original by remember { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(bestFrame) }
    // Bumped when another burst frame is written over the photo, to reload it.
    var frameWrites by remember { mutableIntStateOf(0) }
    val gpu = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // A Fusion photo starts as its sharpest frame; reload when the merged version replaces it.
    val finishing = photo in PendingPhotos.uris.collectAsState().value

    BackHandler(onBack = onDone)

    LaunchedEffect(photo, finishing, frameWrites) {
        val started = System.nanoTime()
        withContext(Dispatchers.Default) {
            val bitmap = loadPhoto(context, photo, maxSide = PREVIEW_SIDE)
            base = bitmap
            val mattes = MultiClassSegmenter(context).use { it.mattes(bitmap) }
            val face = FaceMesh(context, gpu = false).use { it.detect(bitmap, 0) }
            val scale = GRID_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
            val grid = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
            val pixels = IntArray(grid.width * grid.height).also { grid.getPixels(it, 0, grid.width, 0, 0, grid.width, grid.height) }
            val built = RelightMaps.build(pixels, grid.width, grid.height, mattes, face)
            grid.recycle()
            puck = if (edit != null) Offset(edit.puckX, edit.puckY) else initialLight.defaultPuck(built.face, aspect(bitmap)).let { Offset(it.first, it.second) }
            maps = built
        }
        UsageLog.event("review_ready", "ms" to (System.nanoTime() - started) / 1_000_000, "face" to (maps?.face != null), "finishing" to finishing)
    }
    val preview = remember(base, maps, lut) {
        val b = base
        val m = maps
        if (gpu && b != null && m != null) RelightPreview(b, m, lut) else null
    }
    fun light(b: Bitmap, m: RelightMaps) = Relight.light(puck.x, puck.y, m.face, aspect(b))

    if (!gpu) {
        // Before Android 13 there is no runtime shader: render on the CPU after each change.
        LaunchedEffect(base, maps, recipe, puck, strength, lut) {
            val b = base ?: return@LaunchedEffect
            val m = maps ?: return@LaunchedEffect
            val relighter = Relighter(recipe, m, light(b, m), strength, lut, aspect(b))
            shown = withContext(Dispatchers.Default) { b.copy(Bitmap.Config.ARGB_8888, true).apply { editPixels(relighter::apply) } }
        }
    }

    val edited = recipe != Relight.OFF || look != LookPreset.NATURAL
    var sharing by remember { mutableStateOf(false) }
    // The edit a share already saved, so Save afterwards does not write a second identical copy.
    val editKey = listOf(recipe, look, strength, puck)
    var savedEdit by remember { mutableStateOf<List<Any>?>(null) }

    /**
     * Writes the edited copy (relight, then the look) next to the original, with its recipe, and calls
     * [then] on the main thread with the copy, or null if it failed. False if the photo is not ready yet.
     */
    fun saveEdit(then: (Uri?) -> Unit): Boolean {
        val m = maps ?: return false
        val b = base ?: return false
        val relighter = Relighter(recipe, m, light(b, m), strength, lut, aspect(b))
        val made = EditRecipe(photo, look.name, recipe.name, strength, puck.x, puck.y)
        val name = suffix(recipe, look)
        val app = context.applicationContext
        PendingPhotos.scope.launch {
            val started = System.nanoTime()
            val copy = saveEditedCopy(app, photo, name, relighter::apply)
            if (copy != null) EditRecipe.save(app, copy, made)
            UsageLog.event("edit_saved", "ok" to (copy != null), "ms" to (System.nanoTime() - started) / 1_000_000)
            withContext(Dispatchers.Main) { then(copy) }
        }
        return true
    }

    fun share(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        val image = base
        if (image != null) {
            fun fit(size: Size): Triple<Float, Float, Float> {
                val scale = minOf(size.width / image.width, size.height / image.height)
                return Triple((size.width - image.width * scale) / 2, (size.height - image.height * scale) / 2, scale)
            }
            val dragLight = Modifier.pointerInput(image, recipe) {
                if (!recipe.puck) return@pointerInput
                fun place(p: Offset) {
                    val (left, top, scale) = fit(Size(size.width.toFloat(), size.height.toFloat()))
                    puck = Offset(((p.x - left) / (image.width * scale)).coerceIn(0f, 1f), ((p.y - top) / (image.height * scale)).coerceIn(0f, 1f))
                }
                detectDragGestures(onDragStart = ::place) { change, _ -> place(change.position) }
            }
            // Hold to see the photo as shot; a drag cancels the hold, so it never fights the light puck.
            val holdOriginal = Modifier.pointerInput(image) {
                detectTapGestures(onPress = {
                    val show = scope.launch {
                        delay(HOLD_MS)
                        original = true
                    }
                    tryAwaitRelease()
                    show.cancel()
                    original = false
                })
            }
            val m = maps
            if (original) {
                Image(image.asImageBitmap(), t("Original photo"), Modifier.fillMaxSize().then(holdOriginal), contentScale = ContentScale.Fit)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && preview != null && m != null) {
                Canvas(Modifier.fillMaxSize().then(holdOriginal).then(dragLight).semantics { contentDescription = t("Photo") }) {
                    val (left, top, scale) = fit(size)
                    preview.update(recipe, light(image, m), strength, left, top, scale)
                    drawRect(ShaderBrush(preview.shader))
                }
            } else {
                Image((shown ?: image).asImageBitmap(), t("Photo"), Modifier.fillMaxSize().then(holdOriginal).then(dragLight), contentScale = ContentScale.Fit)
            }
            if (recipe.puck && m != null && !original) {
                Canvas(Modifier.fillMaxSize()) {
                    val (left, top, scale) = fit(size)
                    val at = Offset(left + puck.x * image.width * scale, top + puck.y * image.height * scale)
                    drawCircle(Color.White.copy(alpha = 0.9f), radius = 14.dp.toPx(), center = at, style = Stroke(3.dp.toPx()))
                    drawCircle(Color(0xFFFFD27F), radius = 6.dp.toPx(), center = at)
                }
            }
        }
        if (maps == null || (!gpu && shown == null)) CircularProgressIndicator(Modifier.align(Alignment.Center))
        // Close, and what is going on with the photo, in one row over the top of it.
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).clickable {
                    UsageLog.event("review_done", "saved" to false, "via" to "close")
                    onDone()
                }.semantics { contentDescription = t("Close") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, null, tint = Color.White) }
            val status = listOfNotNull("Finishing…".takeIf { finishing }, "Preparing…".takeIf { sharing }, "Drag to move the light".takeIf { recipe.puck && !original })
            Spacer(Modifier.weight(1f))
            for (text in status) {
                Text(
                    t(text),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            // Shares what is on screen: the photo as shot, or with a light or look chosen, its edited copy (saved first).
            val canShare = !finishing && !sharing
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).clickable(enabled = canShare) {
                    UsageLog.event("share", "edited" to edited)
                    if (!edited) return@clickable share(photo)
                    sharing = saveEdit { copy ->
                        sharing = false
                        if (copy != null) savedEdit = editKey
                        if (copy != null) share(copy) else Toast.makeText(context, t("Couldn't share the photo"), Toast.LENGTH_SHORT).show()
                    }
                }.semantics { contentDescription = t("Share") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Share, null, tint = if (canShare) Color.White else Color.Gray) }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReviewCard(notes, burst, frame, modifier = Modifier.padding(horizontal = 16.dp), onPick = { i ->
                if (i == frame || finishing) return@ReviewCard
                UsageLog.event("burst_pick", "frame" to i, "best" to bestFrame)
                frame = i
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openOutputStream(photo, "wt")!!.use { out -> burst[i].inputStream().use { it.copyTo(out) } } }.isSuccess
                    }
                    if (!ok) UsageLog.event("error", "where" to "burst_pick")
                    if (ok) frameWrites++ else Toast.makeText(context, t("Couldn't switch frames"), Toast.LENGTH_SHORT).show()
                }
            })
            if (recipe != Relight.OFF) {
                Slider(value = strength, onValueChange = { strength = it }, modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = t("Light strength") })
            }
            // Edge to edge, so the row scrolls under the screen edge instead of being cut off inside the margin.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                for (option in Relight.entries) {
                    FilterChip(
                        selected = option == recipe,
                        onClick = {
                            recipe = option
                            UsageLog.event("review_light", "picked" to option.name)
                            val b = base
                            if (b != null) puck = option.defaultPuck(maps?.face, aspect(b)).let { Offset(it.first, it.second) }
                        },
                        label = { Text(t(option.label)) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                OutlinedButton(onClick = {
                    UsageLog.event("review_done", "saved" to false, "light" to recipe.name)
                    onDone()
                }, modifier = Modifier.weight(1f)) { Text(t("Keep original")) }
                Button(
                    enabled = maps != null && !finishing && !sharing,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        UsageLog.event("review_done", "saved" to true, "light" to recipe.name, "look" to look.name, "strength" to "%.2f".format(strength), "reedit" to (edit != null))
                        if (!edited || savedEdit == editKey) return@Button onDone()
                        // Saving a full-size edit takes seconds; it outlives this screen so the camera is back at once.
                        if (saveEdit { copy ->
                                Toast.makeText(context.applicationContext, t(if (copy != null) "Saved" else "Couldn't save the edited copy"), Toast.LENGTH_SHORT).show()
                            }) onDone()
                    },
                ) { Text(t("Save")) }
            }
        }
    }
}

private fun aspect(b: Bitmap) = b.width.toFloat() / b.height

private fun suffix(recipe: Relight, look: LookPreset) =
    listOf(recipe.takeIf { it != Relight.OFF }?.name, look.takeIf { it != LookPreset.NATURAL }?.name)
        .filterNotNull().joinToString("_").lowercase()

private const val PREVIEW_SIDE = 1440
private const val HOLD_MS = 250L
private const val GRID_SIDE = 1024
