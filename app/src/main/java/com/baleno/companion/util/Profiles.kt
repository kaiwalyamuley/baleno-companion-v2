package com.baleno.companion.util

import android.content.Context
import android.media.AudioManager
import com.baleno.companion.data.Prefs
import com.baleno.companion.data.Settings
import org.json.JSONArray
import org.json.JSONObject

/** A driver's personal set-up. */
data class DriverProfile(
    val name: String,
    val homeAddress: String = "",
    val workAddress: String = "",
    val musicApp: String = "",
    val speedVolume: String = "medium",
    val colorTheme: String = "noir",
    /** Media volume as a fraction of max (0..1), applied when the profile is chosen. */
    val volume: Float = 0.5f,
)

/**
 * Driver profiles ("Kaiwalya", "Family"…). Switching saves the current driver's address, music app,
 * volume and theme into their profile, then loads the next driver's.
 */
object Profiles {
    fun list(s: Settings): List<DriverProfile> = runCatching {
        val arr = JSONArray(s.profilesJson.ifBlank { "[]" })
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DriverProfile(
                name = o.getString("name"),
                homeAddress = o.optString("home"),
                workAddress = o.optString("work"),
                musicApp = o.optString("music"),
                speedVolume = o.optString("speedVolume", "medium"),
                colorTheme = o.optString("theme", "noir"),
                volume = o.optDouble("volume", 0.5).toFloat(),
            )
        }
    }.getOrDefault(emptyList())

    private fun encode(list: List<DriverProfile>): String = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().put("name", p.name).put("home", p.homeAddress).put("work", p.workAddress)
                    .put("music", p.musicApp).put("speedVolume", p.speedVolume).put("theme", p.colorTheme)
                    .put("volume", p.volume.toDouble())
            )
        }
    }.toString()

    private fun currentVolume(context: Context): Float {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    /** Snapshot of the current settings as a profile called [name]. */
    private fun snapshot(context: Context, s: Settings, name: String) = DriverProfile(
        name = name, homeAddress = s.homeAddress, workAddress = s.workAddress, musicApp = s.musicApp,
        speedVolume = s.speedVolume, colorTheme = s.colorTheme, volume = currentVolume(context),
    )

    /** Adds a profile from the current settings (and makes it active if it's the first). */
    fun add(context: Context, prefs: Prefs, name: String) {
        val clean = name.trim().take(24)
        if (clean.isBlank()) return
        prefs.update { s ->
            val list = list(s).filter { !it.name.equals(clean, true) } + snapshot(context, s, clean)
            s.copy(profilesJson = encode(list), activeProfile = s.activeProfile.ifBlank { clean }, driverName = if (s.activeProfile.isBlank()) clean else s.driverName)
        }
    }

    fun remove(prefs: Prefs, name: String) {
        prefs.update { s ->
            val list = list(s).filter { it.name != name }
            s.copy(profilesJson = encode(list), activeProfile = if (s.activeProfile == name) "" else s.activeProfile)
        }
    }

    /** Saves the current driver's set-up, then applies [name]'s. */
    fun switchTo(context: Context, prefs: Prefs, name: String) {
        var target: DriverProfile? = null
        prefs.update { s ->
            val list = list(s).map { p -> if (p.name == s.activeProfile) snapshot(context, s, p.name) else p }
            val next = list.firstOrNull { it.name == name } ?: return@update s
            target = next
            s.copy(
                profilesJson = encode(list), activeProfile = next.name, driverName = next.name,
                homeAddress = next.homeAddress, workAddress = next.workAddress, musicApp = next.musicApp,
                speedVolume = next.speedVolume, colorTheme = next.colorTheme,
            )
        }
        target?.let { p ->
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (p.volume * max).toInt().coerceIn(0, max), 0)
            }
        }
    }
}
