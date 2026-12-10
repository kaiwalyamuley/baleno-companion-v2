package com.baleno.companion.cloud

import android.content.Context
import android.util.Log
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.data.ecoScore
import com.baleno.companion.data.score
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.driveScore
import com.baleno.companion.ui.fuelRange
import com.baleno.companion.util.Weather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Baleno Cloud: sends the car's live status, trips, fuel and service records to your own Supabase
 * account so the web app and the Phone Link app can show them anywhere. Only your login can read
 * them (row-level security). Works over the head unit's internet; when it's offline, the next sync
 * catches up.
 */
object Cloud {
    private const val TAG = "Cloud"
    const val URL_BASE = "https://euafhyijmjoptrylsmdv.supabase.co"
    /** Publishable (public) key: identifies the project; your data is protected by your login. */
    private const val KEY = "sb_publishable_50YDD6UrVRWUP1dLKaMdUg_y-RHGDUu"
    const val WEB_APP = "kaiwalyamuley.github.io/baleno-companion/cloud"

    data class State(
        val email: String? = null,
        val lastSync: Long = 0L,
        val lastLive: Long = 0L,
        val message: String? = null,
        val busy: Boolean = false,
        val live: Boolean = true,
    )

    val state = MutableStateFlow(State())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private lateinit var sp: android.content.SharedPreferences
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        sp = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)
        state.value = State(
            email = sp.getString("email", null),
            lastSync = sp.getLong("lastSync", 0L),
            live = sp.getBoolean("live", true),
        )
        scope.launch { loop() }
    }

    // ── Account ──

    suspend fun signIn(email: String, password: String): Boolean = withContext(Dispatchers.IO) {
        busy("Signing in…")
        val (code, body) = http("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email.trim()).put("password", password).toString(), null)
        if (code in 200..299) {
            saveSession(JSONObject(body)); done("Signed in"); syncSoon(); true
        } else { done(authError(body, "Sign-in failed")); false }
    }

    suspend fun signUp(email: String, password: String): Boolean = withContext(Dispatchers.IO) {
        busy("Creating your account…")
        val (code, body) = http("POST", "/auth/v1/signup", JSONObject().put("email", email.trim()).put("password", password).toString(), null)
        if (code !in 200..299) { done(authError(body, "Couldn't create the account")); return@withContext false }
        val j = JSONObject(body)
        if (j.has("access_token")) { saveSession(j); done("Account created and signed in"); syncSoon() }
        else done("Account created. Open the confirmation email, then sign in here.")
        true
    }

    fun signOut() {
        sp.edit().clear().apply()
        state.value = State(message = "Signed out")
    }

    fun setLive(on: Boolean) {
        sp.edit().putBoolean("live", on).apply()
        state.value = state.value.copy(live = on)
        if (!on) scope.launch { runCatching { clearLive() } }
    }

    fun syncSoon() { scope.launch { runCatching { syncAll() }.onFailure { done("Sync failed: ${it.message}") } } }

    // ── Background loop: live status every 15 s while driving, full sync after a drive and every 10 min ──

    private suspend fun loop() {
        var lastTrip: Long? = null
        var lastFull = 0L
        while (true) {
            try {
                if (state.value.email != null) {
                    val live = Live.status.value
                    val now = System.currentTimeMillis()
                    val tripEnded = lastTrip != null && live.tripId == null
                    lastTrip = live.tripId
                    if (live.tripId != null && state.value.live) pushStatus()
                    if (tripEnded || now - lastFull > 10 * 60_000) {
                        lastFull = now
                        syncAll()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Cloud loop", t)
            }
            delay(15_000)
        }
    }

    /** Uploads everything that changed since the last sync, then the current status. */
    suspend fun syncAll() = lock.withLock {
        val token = token() ?: return@withLock
        val repo = BalenoApp.repo
        val db = repo.db
        val owner = sp.getString("uid", null) ?: return@withLock
        val started = System.currentTimeMillis()
        val since = sp.getLong("tripSync", 0L).let { if (it == 0L) started - 90L * 86_400_000 else it - 86_400_000 }

        // Trips (with a simplified route and the harsh-driving spots).
        val trips = db.trips().observeAll().first().filter { it.endTime == null || it.endTime >= since }
        trips.chunked(25).forEach { chunk ->
            val arr = JSONArray()
            for (t in chunk) {
                val pts = db.points().forTrip(t.id)
                val step = maxOf(1, (pts.size + 399) / 400)
                val route = JSONArray()
                pts.filterIndexed { i, _ -> i % step == 0 || i == pts.lastIndex }.forEach {
                    route.put(JSONArray().put(round5(it.lat)).put(round5(it.lon)).put(it.speedKmh.toInt()))
                }
                val events = JSONArray()
                db.events().forTrip(t.id).forEach { events.put(JSONArray().put(round5(it.lat)).put(round5(it.lon)).put(it.type)) }
                arr.put(JSONObject()
                    .put("owner", owner).put("local_id", t.id)
                    .put("start_time", iso(t.startTime)).put("end_time", t.endTime?.let { iso(it) } ?: JSONObject.NULL)
                    .put("distance_km", t.distanceM / 1000.0).put("max_kmh", t.maxSpeedKmh)
                    .put("moving_min", t.movingTimeMs / 60_000.0).put("idle_min", t.idleTimeMs / 60_000.0)
                    .put("harsh_brakes", t.harshBrakes).put("harsh_accels", t.harshAccels).put("overspeeds", t.overspeedEvents)
                    .put("score", t.score).put("eco_score", t.ecoScore)
                    .put("title", t.title ?: JSONObject.NULL).put("note", t.note ?: JSONObject.NULL)
                    .put("weather", t.weather ?: JSONObject.NULL).put("songs", t.songs ?: JSONObject.NULL)
                    .put("starred", t.starred).put("route", route).put("events", events)
                    .put("updated_at", iso(started)))
            }
            upsert("trips", "owner,local_id", arr, token)
        }

        // Fill-ups added on the phone or web app carry a negative id: copy them into the car's fuel log,
        // then remove the cloud copy (the upload below sends it back under the car's own id).
        val (fc, fb) = http("GET", "/rest/v1/fuel?select=*&local_id=lt.0", null, token)
        if (fc in 200..299) {
            val added = JSONArray(fb)
            for (i in 0 until added.length()) {
                val f = added.getJSONObject(i)
                val time = parseIso(f.optString("time")) ?: continue
                db.fuel().insert(com.baleno.companion.data.FuelEntry(
                    time = time, odometerKm = f.optDouble("odometer_km", repo.odometerKm()),
                    litres = f.optDouble("litres", 0.0), pricePerLitre = f.optDouble("price_per_l", 0.0),
                    fullTank = f.optBoolean("full_tank", false),
                ))
                http("DELETE", "/rest/v1/fuel?local_id=eq.${f.getLong("local_id")}", null, token)
            }
            if (added.length() > 0) Log.i(TAG, "Imported ${added.length()} fill-ups from the phone")
        }

        // Fuel, service plan and service history are small: send them whole.
        val fuel = db.fuel().observeAll().first()
        upsert("fuel", "owner,local_id", JSONArray().apply {
            fuel.forEach { put(JSONObject().put("owner", owner).put("local_id", it.id).put("time", iso(it.time)).put("odometer_km", it.odometerKm).put("litres", it.litres).put("price_per_l", it.pricePerLitre).put("full_tank", it.fullTank)) }
        }, token)
        upsert("maintenance", "owner,local_id", JSONArray().apply {
            db.maintenance().observeAll().first().forEach {
                put(JSONObject().put("owner", owner).put("local_id", it.id).put("name", it.name)
                    .put("interval_km", it.intervalKm ?: JSONObject.NULL).put("interval_days", it.intervalDays ?: JSONObject.NULL)
                    .put("last_done_km", it.lastDoneKm ?: JSONObject.NULL).put("last_done_date", it.lastDoneDate?.let { d -> iso(d) } ?: JSONObject.NULL))
            }
        }, token)
        upsert("service_log", "owner,local_id", JSONArray().apply {
            db.serviceLog().observeAll().first().forEach { put(JSONObject().put("owner", owner).put("local_id", it.id).put("item_name", it.itemName).put("time", iso(it.time)).put("odometer_km", it.odometerKm)) }
        }, token)

        sp.edit().putLong("tripSync", started).putLong("lastSync", started).apply()
        state.value = state.value.copy(lastSync = started, message = "Synced ${trips.size} recent trips, ${fuel.size} fuel entries")
        pushStatus(force = true)
    }

    /** The car's live row: where it is, speed, current trip, parking spot, odometer, range. */
    suspend fun pushStatus(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - state.value.lastLive < 14_000) return
        val token = token() ?: return
        val owner = sp.getString("uid", null) ?: return
        val repo = BalenoApp.repo
        val s = repo.prefs.current
        val live = Live.status.value
        val gps = Gps.health.value
        val odo = repo.odometerKm()
        // Same estimate as the car's own fuel screen: last full tank + top-ups − distance at your average km/l.
        val fuelInfo = runCatching {
            val entries = repo.db.fuel().observeAll().first()
            fuelRange(entries, odo, com.baleno.companion.data.fuelStats(entries).avgKmpl ?: s.defaultKmpl, s.tankLitres)
        }.getOrNull()
        val range = fuelInfo?.km
        val share = state.value.live
        val j = JSONObject().put("owner", owner).put("updated_at", iso(now))
            .put("moving", live.tripId != null && live.speedKmh > 3)
            .put("speed_kmh", if (share) live.speedKmh else 0.0)
            .put("heading", if (share) live.bearing ?: JSONObject.NULL else JSONObject.NULL)
            .put("lat", if (share) gps.lat ?: JSONObject.NULL else JSONObject.NULL)
            .put("lon", if (share) gps.lon ?: JSONObject.NULL else JSONObject.NULL)
            .put("trip_local_id", live.tripId ?: JSONObject.NULL)
            .put("trip_km", if (live.tripId != null) live.tripDistanceM / 1000.0 else JSONObject.NULL)
            .put("trip_score", if (live.tripId != null) live.driveScore else JSONObject.NULL)
            .put("odometer_km", odo).put("range_km", range ?: JSONObject.NULL)
            .put("fuel_l", fuelInfo?.litres ?: JSONObject.NULL).put("tank_l", s.tankLitres).put("fuel_estimated", true)
            .put("weather", Weather.now.value?.let { "${it.tempC}° ${it.description}" } ?: JSONObject.NULL)
            .put("now_playing", NowPlaying.track.value?.let { "${it.title} · ${it.artist}".trimEnd(' ', '·') } ?: JSONObject.NULL)
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("car_name", s.driverName.takeIf { it.isNotBlank() }?.let { "$it's Baleno" } ?: "Baleno")
        if (!s.parkLat.isNaN()) {
            j.put("park_lat", s.parkLat).put("park_lon", s.parkLon).put("park_time", if (s.parkTime > 0) iso(s.parkTime) else JSONObject.NULL)
        }
        upsert("car_status", "owner", JSONArray().put(j), token)
        state.value = state.value.copy(lastLive = now)
    }

    private suspend fun clearLive() {
        val token = token() ?: return
        val owner = sp.getString("uid", null) ?: return
        upsert("car_status", "owner", JSONArray().put(JSONObject().put("owner", owner).put("lat", JSONObject.NULL).put("lon", JSONObject.NULL).put("speed_kmh", 0)), token)
    }

    // ── Plumbing ──

    private fun upsert(table: String, conflict: String, rows: JSONArray, token: String) {
        if (rows.length() == 0) return
        val (code, body) = http(
            "POST", "/rest/v1/$table?on_conflict=$conflict", rows.toString(), token,
            mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
        )
        if (code !in 200..299) throw IllegalStateException("$table: HTTP $code ${body.take(160)}")
    }

    /** Uploads a diagnostic report to the user's cloud account (blocking; call off the main thread). */
    fun uploadDiagnostic(kind: String, body: String): String {
        val t = token() ?: return "Not uploaded: sign in under Settings → Cloud & phone first."
        val row = JSONObject().put("kind", kind).put("app_version", BuildConfig.VERSION_NAME).put("body", body.take(50_000))
        val (code, resp) = http("POST", "/rest/v1/diagnostics", row.toString(), t, mapOf("Prefer" to "return=minimal"))
        return if (code in 200..299) "Uploaded to your cloud account." else "Upload failed (HTTP $code ${resp.take(80)})"
    }

    /** A valid access token, refreshed when it's about to expire. Null when signed out or offline. */
    private fun token(): String? {
        val access = sp.getString("access", null) ?: return null
        if (System.currentTimeMillis() < sp.getLong("expires", 0L) - 60_000) return access
        val refresh = sp.getString("refresh", null) ?: return null
        val (code, body) = http("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh).toString(), null)
        return when {
            code in 200..299 -> { saveSession(JSONObject(body)); sp.getString("access", null) }
            code in 400..499 -> { signOut(); state.value = state.value.copy(message = "Signed out: please sign in again"); null }
            else -> null
        }
    }

    private fun saveSession(j: JSONObject) {
        val user = j.optJSONObject("user")
        sp.edit()
            .putString("access", j.getString("access_token"))
            .putString("refresh", j.getString("refresh_token"))
            .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
            .apply {
                if (user != null) { putString("uid", user.getString("id")); putString("email", user.optString("email")) }
            }
            .apply()
        state.value = state.value.copy(email = sp.getString("email", null))
    }

    private fun http(method: String, path: String, body: String?, token: String?, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = URL(URL_BASE + path).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("apikey", KEY)
            c.setRequestProperty("Content-Type", "application/json")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to text
        } catch (t: Throwable) {
            Log.w(TAG, "$method $path failed: ${t.message}")
            -1 to (t.message ?: "No internet")
        } finally { c.disconnect() }
    }

    private fun authError(body: String, fallback: String): String = runCatching {
        val j = JSONObject(body)
        j.optString("msg").ifBlank { j.optString("error_description") }.ifBlank { j.optString("message") }.ifBlank { fallback }
    }.getOrDefault(if (body.isBlank()) fallback else "$fallback: $body")

    private fun busy(msg: String) { state.value = state.value.copy(busy = true, message = msg) }
    private fun done(msg: String) { state.value = state.value.copy(busy = false, message = msg) }

    private val isoFmt = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }
    private fun iso(ms: Long): String = isoFmt.get()!!.format(Date(ms))
    private fun round5(v: Double) = Math.round(v * 1e5) / 1e5

    /** Postgres timestamptz ("2026-12-03T10:23:13.422+00:00" and similar) → epoch ms. */
    private fun parseIso(s: String): Long? = runCatching {
        // Normalise fractional seconds to exactly 3 digits and "Z" to +00:00, then parse (works on API 24).
        var t = s.trim().replace(" ", "T").replace(Regex("Z$"), "+00:00")
        t = if (Regex("""\.\d+""").containsMatchIn(t)) t.replace(Regex("""\.(\d+)""")) { "." + (it.groupValues[1] + "00").take(3) }
            else t.replace(Regex("""(T\d{2}:\d{2}:\d{2})"""), "$1.000")
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).parse(t)?.time
    }.getOrNull()
}
