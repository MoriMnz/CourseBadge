package com.example.coursebadge.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// Requirement 1: runtime location

// What a check-in attempt can come back as. A sealed interface rather than a
// nullable Location, because "we don't have permission" and "the GPS couldn't
// get a fix" need different messages on screen, and a null can't tell them
// apart.
sealed interface CheckInResult {
    data class OnCampus(val distanceMeters: Float) : CheckInResult
    data class OffCampus(val distanceMeters: Float) : CheckInResult
    data object PermissionDenied : CheckInResult
    data object LocationUnavailable : CheckInResult
}

class LocationHelper(private val context: Context) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Reads the device's current position and compares it to campus.
     *
     * The permission is re-checked here even though the UI already asked for
     * it. A permission can be revoked from Settings while the app is in the
     * background, so the check at the moment of use is the one that counts -
     * and it is also what stops the SecurityException this would otherwise
     * throw.
     */
    @SuppressLint("MissingPermission") // guarded by hasLocationPermission() above
    suspend fun checkIn(): CheckInResult {
        if (!hasLocationPermission()) return CheckInResult.PermissionDenied

        val location = currentLocation() ?: return CheckInResult.LocationUnavailable

        // distanceTo() does the great-circle math for us, in meters. Doing it
        // by hand with latitude and longitude deltas would be wrong, since a
        // degree of longitude is not the same distance everywhere.
        val distance = location.distanceTo(CAMPUS_LOCATION)

        return if (distance <= CAMPUS_RADIUS_METERS) {
            CheckInResult.OnCampus(distance)
        } else {
            CheckInResult.OffCampus(distance)
        }
    }

    /**
     * getCurrentLocation() rather than getLastLocation(): the last known
     * location can be hours old and from another city, which for a check-in is
     * worse than no answer at all. This asks for a fresh fix.
     *
     * The Play Services API is callback-based, so suspendCancellableCoroutine
     * bridges it into a suspend function. The invokeOnCancellation block is the
     * part that matters - if the screen goes away while the GPS is still
     * working, the request is cancelled instead of leaking.
     */
    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location? = suspendCancellableCoroutine { cont ->
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(MAX_FIX_AGE_MS)
            .setDurationMillis(FIX_TIMEOUT_MS)
            .build()

        val cancellationSource = com.google.android.gms.tasks.CancellationTokenSource()

        fusedLocationClient.getCurrentLocation(request, cancellationSource.token)
            .addOnSuccessListener { location -> cont.resumeIfActive(location) }
            // A failure here is an ordinary outcome (no GPS signal indoors, for
            // example), so it resolves to null instead of throwing.
            .addOnFailureListener { cont.resumeIfActive(null) }

        cont.invokeOnCancellation { cancellationSource.cancel() }
    }

    private fun CancellableContinuation<Location?>.resumeIfActive(value: Location?) {
        if (isActive) resume(value)
    }

    companion object {
        // NMSU Las Cruces main campus, near Corbett Center
        const val CAMPUS_LATITUDE = 32.2795
        const val CAMPUS_LONGITUDE = -106.7503

        // Generous on purpose. Campus is about a mile across and a phone fix
        // indoors can be off by a hundred meters or more, so a tight radius
        // would reject students who really are in the building.
        const val CAMPUS_RADIUS_METERS = 1_500f

        private const val MAX_FIX_AGE_MS = 30_000L
        private const val FIX_TIMEOUT_MS = 10_000L

        private val CAMPUS_LOCATION = Location("campus").apply {
            latitude = CAMPUS_LATITUDE
            longitude = CAMPUS_LONGITUDE
        }
    }
}
