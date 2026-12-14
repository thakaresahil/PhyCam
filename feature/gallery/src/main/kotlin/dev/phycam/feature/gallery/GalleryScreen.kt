package dev.phycam.feature.gallery

import dev.phycam.core.ui.t
import dev.phycam.core.ui.UsageLog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import android.content.ContentUris
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phycam.core.gallery.EditRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** PhyCam's own photos, newest first, three to a row; edited copies carry an EDIT badge. Long press moves one to the bin. */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun GalleryScreen(onOpen: (Uri) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var photos by remember { mutableStateOf<List<Uri>?>(null) }
    // The system asks before binning and the list reloads through the observer below.
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        UsageLog.event("photo_deleted", "done" to (it.resultCode == Activity.RESULT_OK))
    }
    var edited by remember { mutableStateOf(emptySet<Long>()) }
    // Edits save in the background after the review closes; reload when MediaStore changes.
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                changes++
            }
        }
        context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(changes) {
        if (changes > 0) delay(RELOAD_DELAY_MS) // the recipe is written just after the copy is published
        withContext(Dispatchers.IO) {
            edited = EditRecipe.editedIds(context)
            photos = runCatching { phyCamPhotos(context.contentResolver) }.getOrDefault(emptyList())
        }
    }
    Column(modifier.fillMaxSize().background(Color(0xFF0A0A0A)).statusBarsPadding()) {
        val list = photos
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = t("Back") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Text(t("Photos"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
            if (!list.isNullOrEmpty()) Text("  ${list.size}", color = Color(0xFF888888), fontSize = 16.sp)
        }
        if (list != null && list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(t("No photos yet"), color = Color(0xFFAAAAAA), fontSize = 16.sp)
            }
        }
        LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(2.dp)) {
            items(list.orEmpty(), key = { it.toString() }) { uri ->
                Thumb(
                    uri,
                    ContentUris.parseId(uri) in edited,
                    onClick = {
                        UsageLog.event("gallery_open", "position" to list.orEmpty().indexOf(uri), "of" to list?.size)
                        onOpen(uri)
                    },
                    // shortcut: no delete on Android 10, which lacks the bin request; add a delete with a RecoverableSecurityException retry if 10 users ask.
                    onDelete = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        { trash.launch(IntentSenderRequest.Builder(MediaStore.createTrashRequest(context.contentResolver, listOf(uri), true).intentSender).build()) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun Thumb(uri: Uri, edited: Boolean, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(uri, Size(THUMB_PX, THUMB_PX), null) }.getOrNull() }
    }
    Box(
        Modifier.padding(2.dp).aspectRatio(1f).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1D1D1D))
            .combinedClickable(onLongClickLabel = onDelete?.let { t("Delete") }, onLongClick = onDelete, onClick = onClick)
            .semantics { contentDescription = t(if (edited) "Edited photo" else "Photo") },
    ) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (edited) {
            Text(
                t("EDIT"),
                color = Color.Black,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFFFB300)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/** Pictures/PhyCam in MediaStore, newest first. */
private fun phyCamPhotos(resolver: android.content.ContentResolver): List<Uri> =
    resolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Images.Media._ID),
        "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
        arrayOf("Pictures/PhyCam%"),
        "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC",
    )?.use { c ->
        buildList { while (c.moveToNext()) add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0))) }
    }.orEmpty()

private const val THUMB_PX = 256
private const val RELOAD_DELAY_MS = 500L
