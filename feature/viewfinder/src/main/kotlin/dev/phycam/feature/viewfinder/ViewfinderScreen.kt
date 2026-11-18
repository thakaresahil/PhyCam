package dev.phycam.feature.viewfinder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.phycam.core.ui.PhyCamTheme

/** Camera screen. Shows a placeholder until the CameraX preview arrives in milestone 1. */
@Composable
fun ViewfinderScreen(modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PhyCam", style = MaterialTheme.typography.displayMedium)
            Text("Camera coming soon", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Preview
@Composable
private fun ViewfinderScreenPreview() {
    PhyCamTheme { ViewfinderScreen() }
}
