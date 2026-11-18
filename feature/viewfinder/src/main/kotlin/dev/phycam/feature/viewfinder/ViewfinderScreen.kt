package dev.phycam.feature.viewfinder

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.phycam.core.camera.bindBackCamera
import dev.phycam.core.model.SensorState
import dev.phycam.core.perception.PoseDetection
import dev.phycam.core.perception.PoseDetector
import dev.phycam.core.sensors.orientationFlow
import java.util.concurrent.Executors

/** Camera screen: live preview with the level guide and the pose skeleton on top. */
@Composable
fun ViewfinderScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (granted) {
        CameraWithOverlay(modifier)
    } else {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PhyCam needs the camera to coach your photos.")
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        }
    }
}

@Composable
private fun CameraWithOverlay(modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensors by remember { context.orientationFlow() }
        .collectAsStateWithLifecycle(SensorState(rollDegrees = 0f, pitchDegrees = 90f))
    var detection by remember { mutableStateOf<PoseDetection?>(null) }
    var inferenceMs by remember { mutableStateOf(0L) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val detector = lazy { PoseDetector(context) }
        bindBackCamera(context, lifecycleOwner, previewView, executor) { image ->
            image.use {
                val start = System.nanoTime()
                detection = detector.value.detect(it)
                inferenceMs = (System.nanoTime() - start) / 1_000_000
            }
        }
        onDispose {
            // Close on the analysis thread so it never races a running detection.
            executor.execute { if (detector.isInitialized()) detector.value.close() }
            executor.shutdown()
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Overlay(detection = detection, sensors = sensors, modifier = Modifier.fillMaxSize())
        Text(
            text = "pose ${inferenceMs} ms",
            color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 48.dp, start = 16.dp),
        )
    }
}
