package dev.phycam.core.coach

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Where the sun is: [elevation] above the horizon and [azimuth] clockwise from north, in degrees. */
data class SunPosition(val elevation: Float, val azimuth: Float)

/**
 * NOAA's solar position formulas (the ones behind its solar calculator), without the refraction
 * correction, so [SunPosition.elevation] is geometric.
 */
fun sunPosition(latitude: Double, longitude: Double, epochMillis: Long): SunPosition {
    fun rad(d: Double) = Math.toRadians(d)
    fun deg(r: Double) = Math.toDegrees(r)
    val t = (epochMillis / DAY_MS + 2440587.5 - 2451545.0) / 36525.0
    val meanLong = (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)
    val meanAnomaly = 357.52911 + t * (35999.05029 - 0.0001537 * t)
    val ecc = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
    val centre = sin(rad(meanAnomaly)) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
        sin(rad(2 * meanAnomaly)) * (0.019993 - 0.000101 * t) + sin(rad(3 * meanAnomaly)) * 0.000289
    val omega = 125.04 - 1934.136 * t
    val apparentLong = meanLong + centre - 0.00569 - 0.00478 * sin(rad(omega))
    val obliquity = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60 + 0.00256 * cos(rad(omega))
    val decl = asin(sin(rad(obliquity)) * sin(rad(apparentLong)))
    val y = tan(rad(obliquity / 2)).let { it * it }
    val eqTimeMin = 4 * deg(
        y * sin(2 * rad(meanLong)) - 2 * ecc * sin(rad(meanAnomaly)) +
            4 * ecc * y * sin(rad(meanAnomaly)) * cos(2 * rad(meanLong)) -
            0.5 * y * y * sin(4 * rad(meanLong)) - 1.25 * ecc * ecc * sin(2 * rad(meanAnomaly)),
    )
    val trueSolarMin = (epochMillis.mod(DAY_MS.toLong()) / 60_000.0 + eqTimeMin + 4 * longitude).mod(1440.0)
    val hourAngle = trueSolarMin / 4 - 180
    val lat = rad(latitude)
    val zenith = acos((sin(lat) * sin(decl) + cos(lat) * cos(decl) * cos(rad(hourAngle))).coerceIn(-1.0, 1.0))
    val fromSouth = deg(acos(((sin(lat) * cos(zenith) - sin(decl)) / (cos(lat) * sin(zenith))).coerceIn(-1.0, 1.0)))
    val azimuth = if (hourAngle > 0) (fromSouth + 180).mod(360.0) else (540 - fromSouth).mod(360.0)
    return SunPosition((90 - deg(zenith)).toFloat(), azimuth.toFloat())
}

/** Sun low enough for warm, soft light. */
fun isGoldenHour(sun: SunPosition) = sun.elevation in GOLDEN_LOW..GOLDEN_HIGH

/**
 * Badge text for golden hour: how long it lasts or how soon it starts, when within 90 minutes; null
 * otherwise.
 */
fun goldenHourNote(latitude: Double, longitude: Double, epochMillis: Long): String? {
    fun golden(minutes: Int) = isGoldenHour(sunPosition(latitude, longitude, epochMillis + minutes * 60_000L))
    val now = golden(0)
    val change = (1..NOTE_WITHIN_MIN).firstOrNull { golden(it) != now }
    return when {
        now && change != null -> "Golden hour, $change min left"
        now -> "Golden hour"
        change != null -> "Golden hour in $change min"
        else -> null
    }
}

/** [angle] folded into -180 to 180 degrees. */
fun signedDegrees(angle: Float): Float = ((angle + 180f).mod(360f)) - 180f

private const val DAY_MS = 86_400_000.0
private const val GOLDEN_LOW = -4f
private const val GOLDEN_HIGH = 6f
private const val NOTE_WITHIN_MIN = 90
