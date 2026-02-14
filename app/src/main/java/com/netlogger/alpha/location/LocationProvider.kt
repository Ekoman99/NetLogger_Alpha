package com.netlogger.alpha.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.netlogger.alpha.data.LocationData
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Location provider using Google's Fused Location Provider
 * for accurate, battery-efficient location updates.
 */
class LocationProvider(private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient by lazy {
        LocationServices.getFusedLocationProviderClient(context)
    }

    // Current best location from continuous updates
    private var currentLocation: Location? = null
    private var isTracking = false

    // Listener for location updates
    private var locationListener: ((Location) -> Unit)? = null

    private val continuousLocationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                // Keep the location with best accuracy
                val current = currentLocation
                if (current == null || location.accuracy <= current.accuracy) {
                    currentLocation = location
                }
                locationListener?.invoke(location)
            }
        }
    }

    /**
     * Check if location permissions are granted
     */
    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Start continuous location updates (call in onResume)
     */
    @SuppressLint("MissingPermission")
    fun startContinuousUpdates(onLocationUpdate: ((Location) -> Unit)? = null) {
        if (!hasPermission() || isTracking) {
            return
        }

        locationListener = onLocationUpdate

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000 // Update every 2 seconds
        ).apply {
            setMinUpdateIntervalMillis(1000)
            setWaitForAccurateLocation(false)
        }.build()

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                continuousLocationCallback,
                Looper.getMainLooper()
            )
            isTracking = true
        } catch (e: Exception) {
            // Handle error silently
        }
    }

    /**
     * Stop continuous location updates (call in onPause)
     */
    fun stopContinuousUpdates() {
        if (isTracking) {
            fusedLocationClient.removeLocationUpdates(continuousLocationCallback)
            isTracking = false
            locationListener = null
        }
    }

    /**
     * Get the current cached location (from continuous updates)
     */
    fun getCachedLocation(): LocationData? {
        return currentLocation?.toLocationData()
    }

    /**
     * Get current accuracy in meters (or null if no location)
     */
    fun getCurrentAccuracy(): Float? {
        return currentLocation?.accuracy
    }

    /**
     * Check if we have a good location (accuracy <= threshold)
     */
    fun hasGoodLocation(thresholdMeters: Float = 10f): Boolean {
        return currentLocation?.let { it.accuracy <= thresholdMeters } ?: false
    }

    /**
     * Get current location - uses cached location if available and accurate,
     * otherwise requests a fresh one.
     *
     * @param timeoutMs Maximum time to wait for location (default 10 seconds)
     * @return LocationData or null if location cannot be obtained
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(timeoutMs: Long = 10000): LocationData? {
        if (!hasPermission()) {
            return null
        }

        // If we have a good cached location from continuous updates, use it
        currentLocation?.let { cached ->
            if (cached.accuracy <= 15f) {
                return cached.toLocationData()
            }
        }

        return withTimeoutOrNull(timeoutMs) {
            // First, try to get fresh location with high accuracy
            val freshLocation = getFreshLocation()

            if (freshLocation != null) {
                currentLocation = freshLocation
                freshLocation.toLocationData()
            } else {
                // Fallback to cached or last known location
                currentLocation?.toLocationData() ?: getLastKnownLocation()?.toLocationData()
            }
        }
    }

    /**
     * Get a fresh location update
     */
    @SuppressLint("MissingPermission")
    private suspend fun getFreshLocation(): Location? {
        return suspendCancellableCoroutine { continuation ->
            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                1000 // interval in ms
            ).apply {
                setWaitForAccurateLocation(true)
                setMinUpdateIntervalMillis(500)
                setMaxUpdates(1)
                setDurationMillis(8000)
            }.build()

            val locationCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    fusedLocationClient.removeLocationUpdates(this)
                    val location = result.lastLocation
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }

                override fun onLocationAvailability(availability: LocationAvailability) {
                    if (!availability.isLocationAvailable) {
                        fusedLocationClient.removeLocationUpdates(this)
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }
            }

            try {
                fusedLocationClient.requestLocationUpdates(
                    locationRequest,
                    locationCallback,
                    Looper.getMainLooper()
                )

                continuation.invokeOnCancellation {
                    fusedLocationClient.removeLocationUpdates(locationCallback)
                }
            } catch (e: Exception) {
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            }
        }
    }

    /**
     * Get last known location
     */
    @SuppressLint("MissingPermission")
    private suspend fun getLastKnownLocation(): Location? {
        return suspendCancellableCoroutine { continuation ->
            fusedLocationClient.lastLocation
                .addOnSuccessListener { location ->
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }
                .addOnFailureListener {
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }
        }
    }

    /**
     * Convert Android Location to our LocationData
     */
    private fun Location.toLocationData(): LocationData {
        return LocationData(
            latitude = latitude,
            longitude = longitude,
            altitude = if (hasAltitude()) altitude else null,
            accuracy = accuracy,
            speed = if (hasSpeed()) speed else null,
            bearing = if (hasBearing()) bearing else null,
            provider = provider,
            locationTimestamp = time
        )
    }
}