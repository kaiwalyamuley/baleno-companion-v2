package com.baleno.companion.util

import android.content.Context
import android.location.Geocoder
import android.location.Location
import com.baleno.companion.data.Settings

/**
 * Trip journal helpers: remembers songs heard during the current trip and names finished trips
 * ("Home → Office", "Baner → Kothrud").
 */
object Journal {
    private val songs = LinkedHashSet<String>()

    @Synchronized
    fun onSong(song: String) {
        if (song.isNotBlank() && songs.size < 30) songs += song
    }

    /** Songs since the last call (the trip that just ended). */
    @Synchronized
    fun takeSongs(): List<String> = songs.toList().also { songs.clear() }

    private val geoCache = HashMap<String, Pair<Double, Double>?>()

    @Suppress("DEPRECATION")
    private fun coordsOf(context: Context, address: String): Pair<Double, Double>? {
        if (address.isBlank()) return null
        return synchronized(geoCache) {
            geoCache.getOrPut(address) {
                runCatching {
                    if (!Geocoder.isPresent()) null
                    else Geocoder(context).getFromLocationName(address, 1)?.firstOrNull()?.let { it.latitude to it.longitude }
                }.getOrNull()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun label(context: Context, s: Settings, lat: Double, lon: Double): String {
        val d = FloatArray(1)
        coordsOf(context, s.homeAddress)?.let { (a, b) ->
            Location.distanceBetween(lat, lon, a, b, d); if (d[0] < 400) return "Home"
        }
        coordsOf(context, s.workAddress)?.let { (a, b) ->
            Location.distanceBetween(lat, lon, a, b, d); if (d[0] < 400) return "Office"
        }
        return runCatching {
            if (!Geocoder.isPresent()) null
            else Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.subLocality ?: it.thoroughfare ?: it.locality }
        }.getOrNull() ?: "Unnamed place"
    }

    /** "Home → Office", or "Around Baner" for a loop. */
    fun name(context: Context, s: Settings, startLat: Double, startLon: Double, endLat: Double, endLon: Double): String {
        val a = label(context, s, startLat, startLon)
        val b = label(context, s, endLat, endLon)
        return if (a == b) "Around $a" else "$a → $b"
    }
}
