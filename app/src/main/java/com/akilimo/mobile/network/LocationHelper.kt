package com.akilimo.mobile.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import io.sentry.Sentry
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Why the phone's own location could not be used; each maps to a localised message. */
enum class LocationProblem { DISABLED, PERMISSION_DENIED, FAILED }

/** One-shot lookup of the phone's approximate position (coarse location is enough to place a farm). */
@Singleton
class LocationHelper @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    companion object {
        private val LOCATION_MAX_AGE_MS = TimeUnit.MINUTES.toMillis(5)
        private val LOCATION_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(10)

        /** Whether the farmer has allowed location access. */
        fun hasPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    sealed class LocationResult {
        data class Success(val location: Location) : LocationResult()
        data class Error(val message: String) : LocationResult()
        object LocationDisabled : LocationResult()
        object PermissionDenied : LocationResult()

        /** The problem to show the farmer; null on success. */
        fun toProblem(): LocationProblem? = when (this) {
            is Success -> null
            LocationDisabled -> LocationProblem.DISABLED
            PermissionDenied -> LocationProblem.PERMISSION_DENIED
            is Error -> LocationProblem.FAILED
        }
    }

    /** A recent fix if one exists, otherwise a fresh one, giving up after a timeout. */
    suspend fun getCurrentLocation(): LocationResult = when {
        !isLocationEnabled() -> LocationResult.LocationDisabled
        !hasPermission(context) -> LocationResult.PermissionDenied
        else -> {
            val cancellation = CancellationTokenSource()
            try {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                    .setMaxUpdateAgeMillis(LOCATION_MAX_AGE_MS)
                    .setDurationMillis(LOCATION_TIMEOUT_MS)
                    .build()
                val location = LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, cancellation.token)
                    .await()
                if (location != null && (location.latitude != 0.0 || location.longitude != 0.0)) {
                    LocationResult.Success(location)
                } else {
                    LocationResult.Error("Unable to get current location")
                }
            } catch (e: SecurityException) {
                Sentry.captureException(e)
                LocationResult.Error("Location permission denied")
            } catch (e: Exception) {
                LocationResult.Error("Error getting location: ${e.message ?: "Unknown error"}")
            } finally {
                cancellation.cancel()
            }
        }
    }

    fun isLocationEnabled(): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return locationManager?.let {
            it.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    it.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } ?: false
    }
}
