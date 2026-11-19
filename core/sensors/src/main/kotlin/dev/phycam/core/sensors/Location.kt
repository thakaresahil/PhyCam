package dev.phycam.core.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager

/**
 * The newest last-known fix from the network or passive providers, or null without one or without
 * location permission. Coarse is plenty for the sun's position.
 */
// Checked on the first line; lint cannot follow the check into the lambda.
@SuppressLint("MissingPermission")
fun Context.lastKnownLocation(): Location? {
    if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = getSystemService(LocationManager::class.java) ?: return null
    return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER).mapNotNull {
        try {
            manager.getLastKnownLocation(it)
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null // provider missing on this phone
        }
    }.maxByOrNull { it.time }
}
