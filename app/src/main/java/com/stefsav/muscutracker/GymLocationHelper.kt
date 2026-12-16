package com.stefsav.muscutracker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val GYM_LAT = 48.8469
private const val GYM_LNG = 2.3765
private const val GYM_RADIUS_METERS = 150f

data class GymPresenceStatus(
    val isAtGym: Boolean,
    val distanceMeters: Float? = null,
    val permissionMissing: Boolean = false
)

fun hasLocationPermission(context: Context): Boolean {
    val fineGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fineGranted || coarseGranted
}

suspend fun checkAtFitnessParkDiderot(context: Context): GymPresenceStatus {
    if (!hasLocationPermission(context)) {
        return GymPresenceStatus(isAtGym = false, permissionMissing = true)
    }

    return try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()

        val currentLoc: Location? = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { cts.cancel() }
            try {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }

        val targetLoc = Location("gym").apply {
            latitude = GYM_LAT
            longitude = GYM_LNG
        }

        if (currentLoc == null) {
            GymPresenceStatus(isAtGym = false)
        } else {
            val dist = currentLoc.distanceTo(targetLoc)
            GymPresenceStatus(
                isAtGym = dist <= GYM_RADIUS_METERS,
                distanceMeters = dist
            )
        }
    } catch (_: Exception) {
        GymPresenceStatus(isAtGym = false)
    }
}
