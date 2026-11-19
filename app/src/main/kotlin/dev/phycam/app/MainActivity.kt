package dev.phycam.app

import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.StudioLight
import dev.phycam.core.ui.PhyCamTheme
import dev.phycam.feature.review.ReviewScreen
import dev.phycam.feature.viewfinder.ViewfinderScreen

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PhyCamTheme {
                var review by remember { mutableStateOf<Triple<Uri, LookPreset, StudioLight>?>(null) }
                val shot = review
                if (shot != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ReviewScreen(photo = shot.first, look = shot.second, initialLight = shot.third, onDone = { review = null })
                } else {
                    ViewfinderScreen(onCaptured = { uri, look, light -> review = Triple(uri, look, light) })
                }
            }
        }
    }
}
