package com.example.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class DeviceLocationSnapshot(
  val latitude: Double,
  val longitude: Double,
  val locality: String = "",
  val subLocality: String = "",
  val adminArea: String = "",
  val countryName: String = "",
  val formattedArea: String = "",
  val accuracyMeters: Int = 0,
  val providerName: String = "",
  val isMapsAppInstalled: Boolean = false,
  val capturedAtMs: Long = System.currentTimeMillis(),
)

/**
 * On-demand Live GPS Location & Google Maps Navigation Agent:
 * - Zero background polling (foreground on-demand only when user asks a location/Maps query or taps Maps).
 * - Resolves fresh fix via FusedLocationProviderClient with LocationManager fallback.
 * - Reverse-geocodes city/neighborhood via Android Geocoder (API 33+ async & legacy fallback).
 * - Builds verified Google Maps Intents (google.navigation:q=, geo:lat,lng?q=, location share) and
 *   reports live Google Maps package availability for UI badging.
 */
@Singleton
class LiveLocationAgent @Inject constructor(
  @ApplicationContext private val context: Context,
) {

  fun hasAnyLocationPermission(): Boolean {
    val fine =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  fun isGoogleMapsInstalled(): Boolean {
    val pm = context.packageManager
    val resolved =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageInfo(GOOGLE_MAPS_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(GOOGLE_MAPS_PACKAGE, 0)
        }
      }.isSuccess
    if (resolved) return true
    val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=India")).setPackage(GOOGLE_MAPS_PACKAGE)
    return navIntent.resolveActivity(pm) != null
  }

  @SuppressLint("MissingPermission")
  suspend fun getOnDemandLocationSnapshot(): DeviceLocationSnapshot? {
    if (!hasAnyLocationPermission()) return null

    val location =
      resolveFusedCurrentLocation()
        ?: resolveFusedLastLocation()
        ?: resolveLocationManagerFallback()
        ?: return null

    val geocoded = reverseGeocodeAddress(location.latitude, location.longitude)
    val locality = geocoded?.locality?.trim().orEmpty()
    val subLocality = geocoded?.subLocality?.trim().orEmpty()
    val adminArea = geocoded?.adminArea?.trim().orEmpty()
    val countryName = geocoded?.countryName?.trim().orEmpty()
    val areaParts =
      listOf(subLocality, locality, adminArea, countryName)
        .filter { it.isNotBlank() }
        .distinct()
    val formattedArea =
      if (areaParts.isNotEmpty()) {
        areaParts.joinToString(", ")
      } else {
        String.format(Locale.US, "%.4f, %.4f", location.latitude, location.longitude)
      }

    return DeviceLocationSnapshot(
      latitude = location.latitude,
      longitude = location.longitude,
      locality = locality,
      subLocality = subLocality,
      adminArea = adminArea,
      countryName = countryName,
      formattedArea = formattedArea,
      accuracyMeters = location.accuracy.roundToInt(),
      providerName = location.provider ?: "fused",
      isMapsAppInstalled = isGoogleMapsInstalled(),
      capturedAtMs = System.currentTimeMillis(),
    )
  }

  @SuppressLint("MissingPermission")
  private suspend fun resolveFusedCurrentLocation(): Location? =
    withTimeoutOrNull(3_500L) {
      suspendCancellableCoroutine { cont ->
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()
        cont.invokeOnCancellation { cts.cancel() }
        runCatching {
          client
            .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
              if (cont.isActive) cont.resume(loc)
            }
            .addOnFailureListener {
              if (cont.isActive) cont.resume(null)
            }
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    }

  @SuppressLint("MissingPermission")
  private suspend fun resolveFusedLastLocation(): Location? =
    withTimeoutOrNull(1_500L) {
      suspendCancellableCoroutine { cont ->
        val client = LocationServices.getFusedLocationProviderClient(context)
        runCatching {
          client.lastLocation
            .addOnSuccessListener { loc ->
              if (cont.isActive) cont.resume(loc)
            }
            .addOnFailureListener {
              if (cont.isActive) cont.resume(null)
            }
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    }

  @SuppressLint("MissingPermission")
  private fun resolveLocationManagerFallback(): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
    return providers
      .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
      .maxByOrNull { it.time }
  }

  private suspend fun reverseGeocodeAddress(lat: Double, lng: Double): Address? {
    if (!Geocoder.isPresent()) return null
    val geocoder = Geocoder(context, Locale.getDefault())
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      withTimeoutOrNull(1_800L) {
        suspendCancellableCoroutine { cont ->
          runCatching {
            geocoder.getFromLocation(lat, lng, 1) { addresses ->
              if (cont.isActive) cont.resume(addresses.firstOrNull())
            }
          }.onFailure {
            if (cont.isActive) cont.resume(null)
          }
        }
      }
    } else {
      withTimeoutOrNull(1_800L) {
        withContext(Dispatchers.IO) {
          @Suppress("DEPRECATION")
          runCatching { geocoder.getFromLocation(lat, lng, 1)?.firstOrNull() }.getOrNull()
        }
      }
    }
  }

  fun buildNearbySearchIntent(
    query: String,
    snapshot: DeviceLocationSnapshot? = null,
  ): Intent = buildNearbySearchIntentStatic(query = query, snapshot = snapshot, preferMapsPackage = isGoogleMapsInstalled())

  fun buildTurnByTurnNavigationIntent(destination: String): Intent =
    buildNavigationIntentStatic(destination = destination, preferMapsPackage = isGoogleMapsInstalled())

  fun buildShareLocationIntent(snapshot: DeviceLocationSnapshot): Intent {
    val shareText = buildShareLocationMessage(snapshot)
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
      }
    return Intent.createChooser(send, "Share Location via Mousomi AI").apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  companion object {
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

    fun formatPromptContext(snapshot: DeviceLocationSnapshot): String {
      val lat = String.format(Locale.US, "%.4f", snapshot.latitude)
      val lng = String.format(Locale.US, "%.4f", snapshot.longitude)
      return "User's on-demand device location: ${snapshot.formattedArea} (coordinates: $lat, $lng, accuracy ~${snapshot.accuracyMeters}m)."
    }

    fun buildShareLocationMessage(snapshot: DeviceLocationSnapshot): String {
      val lat = String.format(Locale.US, "%.5f", snapshot.latitude)
      val lng = String.format(Locale.US, "%.5f", snapshot.longitude)
      return "My current location (${snapshot.formattedArea}): https://maps.google.com/?q=$lat,$lng"
    }

    fun buildNearbySearchIntentStatic(
      query: String,
      snapshot: DeviceLocationSnapshot? = null,
      preferMapsPackage: Boolean = false,
    ): Intent {
      val cleanQuery = query.trim().ifBlank { "places nearby" }
      val uri =
        if (snapshot != null) {
          val lat = String.format(Locale.US, "%.5f", snapshot.latitude)
          val lng = String.format(Locale.US, "%.5f", snapshot.longitude)
          Uri.parse("geo:$lat,$lng?q=${Uri.encode(cleanQuery)}")
        } else {
          Uri.parse("geo:0,0?q=${Uri.encode(cleanQuery)}")
        }
      return Intent(Intent.ACTION_VIEW, uri).apply {
        if (preferMapsPackage) setPackage(GOOGLE_MAPS_PACKAGE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }

    fun buildNavigationIntentStatic(
      destination: String,
      preferMapsPackage: Boolean = false,
    ): Intent =
      Intent(
        Intent.ACTION_VIEW,
        Uri.parse("google.navigation:q=${Uri.encode(destination.trim())}"),
      ).apply {
        if (preferMapsPackage) setPackage(GOOGLE_MAPS_PACKAGE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }

    fun looksLikeLocationOrMapsRequest(rawPrompt: String): Boolean {
      val q = rawPrompt.trim().lowercase(Locale.US)
      if (q.isBlank()) return false
      return listOf(
        "where am i",
        "my location",
        "current location",
        "near me",
        "nearby",
        "nearest",
        "closest ",
        "navigate to",
        "directions to",
        "route to",
        "distance to",
        "how far is",
        "google maps",
        "open maps",
      ).any { it in q }
    }
  }
}
