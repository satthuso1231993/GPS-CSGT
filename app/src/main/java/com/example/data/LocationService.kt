package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class GpsReading(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Int,
    val accuracyMeters: Float
)

class LocationService(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun observeLocation(): Flow<GpsReading> = callbackFlow {
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

        fun emitLocation(loc: Location) {
            val speedKmh = if (loc.hasSpeed()) (loc.speed * 3.6f).roundToInt().coerceAtLeast(0) else 0
            trySend(
                GpsReading(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    speedKmh = speedKmh,
                    accuracyMeters = loc.accuracy
                )
            )
        }

        // Emit last known location immediately if available
        runCatching {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) emitLocation(loc)
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(800L)
            .setMinUpdateDistanceMeters(0f)
            .build()

        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { emitLocation(it) }
            }
        }

        var fusedRegistered = false
        runCatching {
            fusedClient.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
            fusedRegistered = true
        }

        // Also listen to native LocationManager GPS provider as a fallback on devices without Play Services
        val nativeListener = LocationListener { loc -> emitLocation(loc) }
        var nativeRegistered = false
        if (!fusedRegistered && locationManager != null) {
            runCatching {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1500L,
                        0f,
                        nativeListener,
                        Looper.getMainLooper()
                    )
                    nativeRegistered = true
                } else if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        2000L,
                        0f,
                        nativeListener,
                        Looper.getMainLooper()
                    )
                    nativeRegistered = true
                }
            }
        }

        awaitClose {
            if (fusedRegistered) {
                runCatching { fusedClient.removeLocationUpdates(fusedCallback) }
            }
            if (nativeRegistered && locationManager != null) {
                runCatching { locationManager.removeUpdates(nativeListener) }
            }
        }
    }

    suspend fun reverseGeocodeVietnamese(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        val geocoder = Geocoder(context, Locale("vi", "VN"))
        runCatching {
            val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            }
            address?.let { formatVietnameseAddress(it) }
        }.getOrNull()
    }

    private fun formatVietnameseAddress(addr: Address): String {
        val parts = LinkedHashSet<String>()
        addr.thoroughfare?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        addr.subLocality?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        addr.subAdminArea?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        addr.adminArea?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        return if (parts.isNotEmpty()) {
            parts.joinToString(", ")
        } else {
            addr.getAddressLine(0) ?: ""
        }
    }
}
