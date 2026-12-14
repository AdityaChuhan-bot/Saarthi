package com.example.integrations.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.runtime.Immutable
import com.example.actions.PermissionManager
import com.example.data.local.SavedLocationDao
import com.example.data.local.SavedLocationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val provider: String,
    val timestampMillis: Long
) {
    fun formattedCoordinates(): String =
        String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
}

sealed interface LocationResult {
    data class Success(val snapshot: LocationSnapshot) : LocationResult
    data object PermissionRequired : LocationResult
    data object LocationServicesDisabled : LocationResult
    data class Unavailable(val reason: String) : LocationResult
}

/**
 * Foreground-first Android Location integration using native Android LocationManager.
 * - Never continuously tracks location without explicit user action.
 * - Handles disabled GPS, missing permission, and unavailable fixes gracefully.
 * - Supports saved locations, Haversine distance, Maps navigation handoff, and confirmed sharing.
 */
class LocationIntegration(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val savedLocationDao: SavedLocationDao
) {
    val savedLocations: Flow<List<SavedLocationEntity>> = savedLocationDao.observeAll()

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(timeoutMs: Long = 6_000L): LocationResult = withContext(Dispatchers.IO) {
        if (!permissionManager.hasAnyLocationPermission()) {
            return@withContext LocationResult.PermissionRequired
        }
        if (!permissionManager.isLocationServiceEnabled()) {
            return@withContext LocationResult.LocationServicesDisabled
        }

        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext LocationResult.Unavailable("Location service is unavailable on this device.")

        try {
            val providers = listOfNotNull(
                LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).distinct().filter { provider ->
                runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            }

            // Try fresh foreground fix on API 30+ first
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && providers.isNotEmpty()) {
                val activeProvider = providers.first()
                val fresh = withTimeoutOrNull(timeoutMs) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val signal = CancellationSignal()
                        cont.invokeOnCancellation { signal.cancel() }
                        try {
                            manager.getCurrentLocation(
                                activeProvider,
                                signal,
                                context.mainExecutor
                            ) { loc ->
                                if (cont.isActive) cont.resume(loc)
                            }
                        } catch (_: Throwable) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                if (fresh != null) {
                    return@withContext LocationResult.Success(fresh.toSnapshot())
                }
            }

            // Fallback to most recent cached fix across enabled providers
            val bestLastKnown = providers
                .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }

            if (bestLastKnown != null) {
                LocationResult.Success(bestLastKnown.toSnapshot())
            } else {
                LocationResult.Unavailable("No GPS or network location fix is available right now. Try moving outdoors or enabling high-accuracy location.")
            }
        } catch (_: SecurityException) {
            LocationResult.PermissionRequired
        } catch (e: Throwable) {
            LocationResult.Unavailable(e.localizedMessage ?: "Failed to read device location.")
        }
    }

    suspend fun saveLocation(label: String, address: String, latitude: Double, longitude: Double): Long {
        return savedLocationDao.insert(
            SavedLocationEntity(
                label = label.trim(),
                address = address.trim(),
                latitude = latitude,
                longitude = longitude
            )
        )
    }

    suspend fun deleteSavedLocation(id: Long) {
        savedLocationDao.deleteById(id)
    }

    suspend fun getSavedLocationsSnapshot(): List<SavedLocationEntity> =
        savedLocationDao.getAllSnapshot()

    fun openNavigation(destination: String): Boolean {
        val encoded = Uri.encode(destination.trim())
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(geoIntent); true }.getOrDefault(false)
        }
        val webFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://maps.google.com/?q=$encoded")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (webFallback.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(webFallback); true }.getOrDefault(false)
        }
        return false
    }

    fun openNavigationToCoordinates(latitude: Double, longitude: Double, label: String = ""): Boolean {
        val encodedLabel = Uri.encode(label.ifBlank { "Destination" })
        val uri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) return false
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun buildLocationShareMessage(snapshot: LocationSnapshot, note: String = ""): String {
        val mapsLink = String.format(
            Locale.US,
            "https://maps.google.com/?q=%.6f,%.6f",
            snapshot.latitude,
            snapshot.longitude
        )
        return buildString {
            if (note.isNotBlank()) {
                append(note.trim())
                append("\n")
            }
            append("My current location: ")
            append(snapshot.formattedCoordinates())
            append("\n")
            append(mapsLink)
        }
    }

    private fun Location.toSnapshot(): LocationSnapshot = LocationSnapshot(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracy,
        provider = provider ?: "unknown",
        timestampMillis = time
    )

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0088

        /**
         * Pure Haversine distance in kilometers.
         */
        fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2.0) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return EARTH_RADIUS_KM * c
        }
    }
}
