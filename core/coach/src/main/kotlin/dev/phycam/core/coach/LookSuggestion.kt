package dev.phycam.core.coach

import dev.phycam.core.look.LookPreset

private val NATURE = setOf("sky", "sea", "sand", "water", "grass", "tree", "plant", "field", "mountain", "river", "lake", "palm", "flower")
private val STREET = setOf("road", "building", "sidewalk", "car", "skyscraper", "house", "streetlight", "bus", "truck", "signboard")
private val INDOOR = setOf("wall", "floor", "ceiling", "bed", "sofa", "table", "cabinet", "curtain", "chair", "rug")

/**
 * A starting look for the scene: rich colour outdoors in nature, cinematic on streets, warm film
 * indoors, natural otherwise. Whichever group covers most of the frame wins.
 */
fun suggestLook(coverage: Map<String, Float>): LookPreset {
    fun share(group: Set<String>) = group.sumOf { (coverage[it] ?: 0f).toDouble() }
    val best = listOf(
        LookPreset.RICH_CONTRAST to share(NATURE),
        LookPreset.COOL_CINEMATIC to share(STREET),
        LookPreset.WARM_FILM to share(INDOOR),
    ).maxBy { it.second }
    return if (best.second >= MIN_SHARE) best.first else LookPreset.NATURAL
}

private const val MIN_SHARE = 0.3
