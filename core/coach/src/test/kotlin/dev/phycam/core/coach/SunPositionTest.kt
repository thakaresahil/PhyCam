package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.api.Test
import java.time.Instant

class SunPositionTest {
    // Reference: geometric sun positions from the PyEphem ephemeris (no refraction).
    @ParameterizedTest
    @CsvSource(
        "19.0760, 72.8777, 2026-03-20T06:30:00Z, 67.719, 148.280",
        "19.0760, 72.8777, 2026-06-21T10:00:00Z, 50.355, 284.022",
        "19.0760, 72.8777, 2026-12-21T13:15:00Z, -9.316, 248.299",
        "51.5074, -0.1278, 2026-03-20T06:30:00Z, 3.309, 94.391",
        "51.5074, -0.1278, 2026-06-21T10:00:00Z, 53.413, 128.457",
        "51.5074, -0.1278, 2026-12-21T13:15:00Z, 13.196, 197.960",
    )
    fun `matches the reference within half a degree`(lat: Double, lon: Double, time: String, elevation: Float, azimuth: Float) {
        val sun = sunPosition(lat, lon, Instant.parse(time).toEpochMilli())
        assertThat(sun.elevation).isWithin(0.5f).of(elevation)
        assertThat(signedDegrees(sun.azimuth - azimuth)).isWithin(0.5f).of(0f)
    }

    @Test
    fun `golden hour note counts down to the evening low sun`() {
        // London, 21 June: the sun sinks through 6° at about 19:27 UTC.
        val note = goldenHourNote(51.5074, -0.1278, Instant.parse("2026-06-21T18:40:00Z").toEpochMilli())
        assertThat(note).matches("Golden hour in \\d+ min")
        assertThat(goldenHourNote(51.5074, -0.1278, Instant.parse("2026-06-21T12:00:00Z").toEpochMilli())).isNull()
    }
}
