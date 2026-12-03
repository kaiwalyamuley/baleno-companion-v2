package com.baleno.phonelink

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Car alerts from Baleno Cloud. While the Phone Link service runs, the car's live status is checked
 * every minute (every 30 s while it's moving) and you get a notification when:
 *  - the car starts moving and your phone isn't connected to it (so it isn't you driving),
 *  - the car is parked again (with the trip distance),
 *  - the fuel range drops low.
 * Uses its own sign-in (same account as the head unit); only your login can read the car's data.
 */
object CarAlerts {
    private const val TAG = "CarAlerts"
    private const val BASE = "https://euafhyijmjoptrylsmdv.supabase.co"
    /** Publishable (public) key: identifies the project; your data is protected by your login. */
    private const val KEY = "sb_publishable_50YDD6UrVRWUP1dLKaMdUg_y-RHGDUu"
    private const val CHANNEL = "car_alerts"
    const val LOW_RANGE_KM = 60.0

    data class State(val email: String? = null, val message: String? = null, val busy: Boolean = false, val lastCheck: Long = 0L)
    val state = MutableStateFlow(State())

    fun prefs(ctx: Context) = ctx.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        state.value = state.value.copy(email = prefs(ctx).getString("email", null))
    }

    fun enabled(ctx: Context) = prefs(ctx).getString("refresh", null) != null

    // ── Account ──

    fun signIn(ctx: Context, email: String, password: String): Boolean {
        state.value = state.value.copy(busy = true, message = "Signing in…")
        val (code, body) = http(ctx, "POST", "/auth/v1/token?grant_type=password",
            JSONObject().put("email", email.trim()).put("password", password).toString(), null)
        return if (code in 200..299) {
            save(ctx, JSONObject(body))
            state.value = state.value.copy(busy = false, message = "Car alerts are on")
            LinkService.start(ctx)
            true
        } else {
            val msg = runCatching { JSONObject(body).let { it.optString("msg").ifBlank { it.optString("error_description") } } }.getOrNull()
            state.value = state.value.copy(busy = false, message = msg?.ifBlank { null } ?: if (code < 0) "No internet" else "Sign-in failed")
            false
        }
    }

    fun signOut(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        state.value = State(message = "Car alerts are off")
    }

    // ── Watcher (runs on the LinkService's thread) ──

    /** One check; returns how long to wait before the next one. */
    fun check(ctx: Context): Long {
        val p = prefs(ctx)
        val token = token(ctx) ?: return 120_000L
        val (code, body) = http(ctx, "GET", "/rest/v1/car_status?select=moving,updated_at,speed_kmh,trip_km,range_km,car_name", null, token)
        if (code !in 200..299) return 120_000L
        val row = JSONArray(body).optJSONObject(0) ?: return 120_000L
        val updated = parseIso(row.optString("updated_at")) ?: 0L
        val fresh = System.currentTimeMillis() - updated < 3 * 60_000
        val moving = row.optBoolean("moving") && fresh
        val car = row.optString("car_name").ifBlank { "Your Baleno" }
        val wasMoving = p.getBoolean("wasMoving", false)
        state.value = state.value.copy(lastCheck = System.currentTimeMillis())

        if (moving && !wasMoving) {
            p.edit().putFloat("tripMax", 0f).apply()
            // Connected to the car over Phone Link = you're in it, no need to tell you.
            if (p.getBoolean("alertMoved", true) && !Link.connected.value) {
                notify(ctx, 10, "$car is moving", "Started moving at ${row.optDouble("speed_kmh", 0.0).toInt()} km/h. Not you? Open the live map.")
            }
        }
        if (moving) {
            val km = row.optDouble("trip_km", 0.0)
            if (km > p.getFloat("tripMax", 0f)) p.edit().putFloat("tripMax", km.toFloat()).apply()
        }
        if (!moving && wasMoving && p.getBoolean("alertParked", true) && !Link.connected.value) {
            val km = p.getFloat("tripMax", 0f)
            notify(ctx, 11, "$car is parked", if (km > 0.1f) "Trip of %.1f km. Tap to see where.".format(km) else "Tap to see where.")
        }
        p.edit().putBoolean("wasMoving", moving).apply()

        val range = if (row.isNull("range_km")) null else row.optDouble("range_km")
        if (range != null && range < LOW_RANGE_KM && p.getBoolean("alertFuel", true) &&
            System.currentTimeMillis() - p.getLong("lastFuelAlert", 0L) > 12 * 3_600_000L) {
            p.edit().putLong("lastFuelAlert", System.currentTimeMillis()).apply()
            notify(ctx, 12, "Low fuel", "About ${range.toInt()} km of range left in $car.")
        }
        return if (moving) 30_000L else 60_000L
    }

    /** Shows a sample alert so you can check notifications work. */
    fun test(ctx: Context) = notify(ctx, 13, "Car alerts are working", "You'll be told here when your Baleno moves, parks or runs low on fuel.")

    private fun notify(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Car alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Car moved, parked and low fuel"
            })
        }
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
            .build()
        runCatching { nm.notify(id, n) }.onFailure { Log.w(TAG, "notify failed", it) }
    }

    // ── Plumbing ──

    private fun token(ctx: Context): String? {
        val p = prefs(ctx)
        val access = p.getString("access", null) ?: return null
        if (System.currentTimeMillis() < p.getLong("expires", 0L) - 60_000) return access
        val refresh = p.getString("refresh", null) ?: return null
        val (code, body) = http(ctx, "POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh).toString(), null)
        return when {
            code in 200..299 -> { save(ctx, JSONObject(body)); p.getString("access", null) }
            code in 400..499 -> { signOut(ctx); state.value = State(message = "Signed out: sign in again to keep car alerts"); null }
            else -> null
        }
    }

    private fun save(ctx: Context, j: JSONObject) {
        val user = j.optJSONObject("user")
        prefs(ctx).edit()
            .putString("access", j.getString("access_token"))
            .putString("refresh", j.getString("refresh_token"))
            .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
            .apply { if (user != null) putString("email", user.optString("email")) }
            .apply()
        state.value = state.value.copy(email = prefs(ctx).getString("email", null))
    }

    private fun http(ctx: Context, method: String, path: String, body: String?, token: String?): Pair<Int, String> {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("apikey", KEY)
            c.setRequestProperty("Content-Type", "application/json")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            code to ((if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())
        } catch (t: Throwable) {
            -1 to (t.message ?: "")
        } finally { c.disconnect() }
    }

    private fun parseIso(s: String): Long? = runCatching {
        // Postgres timestamptz, e.g. 2026-12-03T10:23:13.422+00:00
        val clean = s.replace(Regex("""\.(\d{3})\d*"""), ".$1").replace("+00:00", "Z")
        val fmt = if (clean.contains('.')) "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'" else "yyyy-MM-dd'T'HH:mm:ss'Z'"
        SimpleDateFormat(fmt, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(clean)?.time
    }.getOrNull()
}
