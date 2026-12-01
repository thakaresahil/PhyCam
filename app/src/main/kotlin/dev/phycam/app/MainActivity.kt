package dev.phycam.app

import android.content.ComponentCallbacks2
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
import dev.phycam.core.coach.ReviewNotes
import dev.phycam.core.gallery.EditRecipe
import dev.phycam.core.look.LookPreset
import dev.phycam.core.look.Relight
import dev.phycam.core.perception.PerceptionHost
import dev.phycam.core.ui.PhyCamTheme
import dev.phycam.core.ui.Lang
import dev.phycam.core.ui.Prefs
import dev.phycam.core.ui.UsageLog
import androidx.compose.runtime.LaunchedEffect
import android.os.BatteryManager
import android.os.PowerManager
import dev.phycam.feature.gallery.GalleryScreen
import dev.phycam.feature.onboarding.OnboardingScreen
import dev.phycam.feature.review.ReviewScreen
import dev.phycam.feature.viewfinder.ViewfinderScreen
import java.io.File

/** What the review screen opens with: a shot just taken, or a photo from the gallery with its recipe. */
private data class Review(
    val photo: Uri,
    val look: LookPreset,
    val light: Relight,
    val notes: ReviewNotes? = null,
    val burst: List<File> = emptyList(),
    val bestFrame: Int = 0,
    val edit: EditRecipe? = null,
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = Prefs.of(this)
        Lang.load(this)
        setContent {
            PhyCamTheme {
                var onboarded by remember { mutableStateOf(prefs.getBoolean(Prefs.ONBOARDED, false)) }
                var review by remember { mutableStateOf<Review?>(null) }
                var gallery by remember { mutableStateOf(false) }
                val shot = review
                val screen = when {
                    !onboarded -> "intro"
                    shot != null -> "review"
                    gallery -> "gallery"
                    else -> "camera"
                }
                LaunchedEffect(screen) { UsageLog.event("screen", "name" to screen) }
                when {
                    !onboarded -> OnboardingScreen(onDone = { onboarded = true })
                    shot != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> ReviewScreen(
                        photo = shot.photo,
                        look = shot.look,
                        initialLight = shot.light,
                        notes = shot.notes,
                        burst = shot.burst,
                        bestFrame = shot.bestFrame,
                        edit = shot.edit,
                        onDone = { review = null },
                    )
                    gallery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> GalleryScreen(
                        onOpen = { review = reviewOf(it) },
                        onBack = { gallery = false },
                    )
                    else -> ViewfinderScreen(
                        onCaptured = { review = Review(it.uri, it.look, it.light, it.notes, it.burst, it.bestFrame) },
                        onGallery = { gallery = true },
                        onReplayIntro = {
                            prefs.edit().putBoolean(Prefs.ONBOARDED, false).apply()
                            onboarded = false
                        },
                    )
                }
            }
        }
    }

    /** An edited copy reopens from its untouched original with its recipe; anything else opens as it is. */
    private fun reviewOf(photo: Uri): Review {
        val recipe = EditRecipe.load(this, photo)
        val originalThere = recipe != null && runCatching { contentResolver.openFileDescriptor(recipe.original, "r")?.close() != null }.getOrDefault(false)
        if (recipe == null || !originalThere) return Review(photo, LookPreset.NATURAL, Relight.OFF)
        return Review(
            photo = recipe.original,
            look = LookPreset.entries.firstOrNull { it.name == recipe.look } ?: LookPreset.NATURAL,
            light = Relight.entries.firstOrNull { it.name == recipe.light } ?: Relight.OFF,
            edit = recipe,
        )
    }

    override fun onStart() {
        super.onStart()
        PerceptionHost.onForeground()
        UsageLog.event("foreground", *phoneState())
    }

    override fun onStop() {
        super.onStop()
        PerceptionHost.onBackground()
        UsageLog.event("background", *phoneState())
    }

    /** Battery percent and thermal status, for the usage log. */
    private fun phoneState(): Array<Pair<String, Any?>> = arrayOf(
        "battery" to getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
        "heat" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) getSystemService(PowerManager::class.java).currentThermalStatus else null,
    )

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        UsageLog.event("trim_memory", "level" to level)
        // Memory pressure while running or once cached; plain UI_HIDDEN waits for the 60 s release instead.
        if (level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            PerceptionHost.releaseNow()
        }
    }
}
