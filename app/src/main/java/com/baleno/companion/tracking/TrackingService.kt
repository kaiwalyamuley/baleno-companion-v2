package com.baleno.companion.tracking

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.SystemClock
import com.baleno.companion.ui.Welcome
import com.baleno.companion.util.WelcomeAudio
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.baleno.companion.BalenoApp
import com.baleno.companion.util.Notifications
import com.baleno.companion.util.Perms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service that logs GPS trips. Uses the plain Android LocationManager (no Google Play
 * Services), because many head units ship without it or with a very old version.
 */
class TrackingService : Service(), TripTracker.Alerts {

    private sealed interface Event {
        data class Fix(val location: Location) : Event
        data object Tick : Event
        data object Stop : Event
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Single consumer → events are processed strictly one after another.
    private val events = Channel<Event>(capacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var locationManager: LocationManager? = null
    private var tone: ToneGenerator? = null
    private var running = false
    private var gpsPresent = true

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val acc = if (location.hasAccuracy()) location.accuracy else null
            Gps.health.update {
                it.copy(
                    lastFixTime = System.currentTimeMillis(),
                    lastAccuracyM = acc,
                    lastProvider = location.provider,
                    lat = location.latitude,
                    lon = location.longitude,
                )
            }
            // Network (Wi-Fi) positions have no speed, so only real GPS feeds trips,
            // unless the head unit has no GPS provider at all.
            if (location.provider == LocationManager.GPS_PROVIDER || !gpsPresent) {
                events.trySend(Event.Fix(location))
            }
        }

        // Must be overridden explicitly: on Android 10 and older these are abstract and
        // missing them crashes with AbstractMethodError.
        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) Gps.health.update { it.copy(gpsEnabled = true) }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                Gps.health.update { it.copy(gpsEnabled = false, satellitesUsed = 0) }
            }
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            var heard = 0
            var best = 0f
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) used++
                val cn0 = status.getCn0DbHz(i)
                if (cn0 > 0f) heard++
                if (cn0 > best) best = cn0
            }
            Gps.health.update {
                it.copy(satellitesInView = status.satelliteCount, satellitesHeard = heard, satellitesUsed = used, bestSignalDb = best)
            }
        }

        override fun onStopped() {
            Gps.health.update { it.copy(satellitesInView = 0, satellitesHeard = 0, satellitesUsed = 0, bestSignalDb = 0f) }
        }
    }

    private var screenOffAt = 0L
    private var tracker: TripTracker? = null

    /** Screen back on after a long "off" = ignition on for head units that sleep instead of rebooting. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffAt = SystemClock.elapsedRealtime()
                    // Screen off ≈ ignition off: remember where the car is parked.
                    val h = Gps.health.value
                    val lat = h.lat
                    val lon = h.lon
                    if (lat != null && lon != null) tracker?.saveParking(lat, lon)
                }
                Intent.ACTION_SCREEN_ON -> {
                    val off = screenOffAt
                    screenOffAt = 0L
                    if (off > 0 && SystemClock.elapsedRealtime() - off >= WAKE_MIN_OFF_MS) welcome("screen on")
                }
                // Some head units report ignition as external power connected / disconnected.
                Intent.ACTION_POWER_DISCONNECTED -> powerOffAt = SystemClock.elapsedRealtime()
                Intent.ACTION_POWER_CONNECTED -> {
                    val off = powerOffAt
                    powerOffAt = 0L
                    if (off > 0 && SystemClock.elapsedRealtime() - off >= WAKE_MIN_OFF_MS) welcome("power")
                }
            }
        }
    }

    private var powerOffAt = 0L

    /** Ignition (ACC) broadcasts sent by several head-unit makers' system software. */
    private val accReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action.orEmpty()
            val on = action.endsWith("ACCON", true) || action.endsWith("ACC_ON", true) ||
                (action == "com.microntek.bootcheck" && intent.getStringExtra("class")?.contains("on", true) == true)
            if (on) welcome("acc")
        }
    }

    /** Plays the welcome sound + animation, at most once every 10 minutes. */
    private fun welcome(reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastWelcomeAt < 10 * 60_000L && lastWelcomeAt != 0L) return
        lastWelcomeAt = now
        Log.i(TAG, "Welcome ($reason)")
        WelcomeAudio.play(this@TrackingService)
        if (BalenoApp.repo.prefs.current.welcomeAnimation) Welcome.replay.value++
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (running) events.trySend(Event.Stop) else stopSelf()
            return START_NOT_STICKY
        }
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) {
            if (intent?.action == ACTION_RESTART) restartUpdates()
        } else if (!begin()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun goForeground(): Boolean {
        if (!Perms.hasLocation(this)) return false
        return try {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            ServiceCompat.startForeground(this, NOTIFICATION_ID, Notifications.tracking(this), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not enter foreground", e)
            false
        }
    }

    private fun begin(): Boolean {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!requestUpdates(lm)) return false
        locationManager = lm
        running = true
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        Live.status.value = Live.status.value.copy(tracking = true)

        // Ignition = head unit just booted (cold start) …
        if (!welcomedThisProcess && SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) {
            welcomedThisProcess = true
            lastWelcomeAt = SystemClock.elapsedRealtime()
            WelcomeAudio.play(this)
        }
        // … or woke from sleep (many units suspend on ACC off instead of shutting down).
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        runCatching {
            ContextCompat.registerReceiver(
                this, accReceiver,
                IntentFilter().apply {
                    listOf(
                        "com.fyt.boot.ACCON", "android.intent.action.ACC_ON", "com.ts.main.ACC_ON",
                        "com.microntek.bootcheck", "com.cayboy.action.ACC_ON", "com.nwd.action.ACC_ON",
                    ).forEach { addAction(it) }
                },
                ContextCompat.RECEIVER_EXPORTED,
            )
        }

        // Head units that never sleep: welcome when you start driving after a long stop.
        scope.launch {
            var lastTrip: Long? = null
            var tripEndedAt = SystemClock.elapsedRealtime()
            Live.status.collect { st ->
                val trip = st.tripId
                if (trip != null && trip != lastTrip) {
                    val parkedFor = SystemClock.elapsedRealtime() - tripEndedAt
                    if (BalenoApp.repo.prefs.current.welcomeOnDrive && parkedFor >= 30 * 60_000L) {
                        withContext(Dispatchers.Main) { welcome("drive after long stop") }
                    }
                }
                if (trip == null && lastTrip != null) tripEndedAt = SystemClock.elapsedRealtime()
                lastTrip = trip
            }
        }

        // v2: phone notifications over Bluetooth (Android companion app and iPhone ANCS).
        val prefs = BalenoApp.repo.prefs.current
        if (prefs.phoneLink) runCatching { com.baleno.companion.phone.PhoneLink.start(this) }
        if (prefs.iphoneLink) runCatching { com.baleno.companion.phone.Ancs.start(this) }
        com.baleno.companion.phone.PhoneAnnouncer.start(this)
        // Pause music while on a call, resume after hang-up.
        CallMusicGuard.start(applicationContext, scope)

        // Trip journal: remember songs heard while a trip is running.
        scope.launch {
            val np = com.baleno.companion.media.NowPlaying
            kotlinx.coroutines.flow.combine(np.track, np.notificationTrack, np.browserTrack, np.broadcastTrack) { a, b, c, d ->
                (a ?: b ?: c ?: d)?.let { t -> if (t.artist.isBlank()) t.title else "${t.title} — ${t.artist}" }
            }.collect { song ->
                if (song != null && Live.status.value.tripId != null) com.baleno.companion.util.Journal.onSong(song)
            }
        }

        val tracker = TripTracker(BalenoApp.repo, this, applicationContext, scope)
        this.tracker = tracker
        scope.launch {
            runCatching { tracker.recover() }.onFailure { Log.e(TAG, "recover failed", it) }
            for (event in events) {
                try {
                    when (event) {
                        is Event.Fix -> tracker.onFix(event.location)
                        Event.Tick -> tracker.onTick()
                        Event.Stop -> {
                            tracker.finish()
                            break
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Never let one bad fix kill trip logging.
                    Log.e(TAG, "Event failed: $event", e)
                }
            }
            withContext(Dispatchers.Main) { stopSelf() }
        }
        scope.launch {
            while (isActive) {
                delay(15_000)
                events.trySend(Event.Tick)
            }
        }
        return true
    }

    /** Ask every useful provider for updates. Works even while Location is switched off:
     *  fixes simply start arriving once the user turns it on. */
    @SuppressLint("MissingPermission")
    private fun requestUpdates(lm: LocationManager): Boolean {
        val providers = runCatching { lm.allProviders }.getOrDefault(emptyList())
        gpsPresent = LocationManager.GPS_PROVIDER in providers
        val gpsOn = gpsPresent && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        Gps.health.update {
            it.copy(serviceRunning = true, gpsPresent = gpsPresent, gpsEnabled = gpsOn, providers = providers)
        }

        var ok = false
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (p !in providers) continue
            try {
                // 0 = every fix the GPS chip produces (1–10 per second depending on the unit).
                val interval = if (p == LocationManager.GPS_PROVIDER) 0L else 10_000L
                lm.requestLocationUpdates(p, interval, 0f, listener, Looper.getMainLooper())
                ok = true
            } catch (e: Exception) {
                Log.w(TAG, "requestLocationUpdates($p) failed", e)
            }
        }
        if (!ok) {
            Log.e(TAG, "No usable location provider. Providers: $providers")
            Gps.health.update { it.copy(serviceRunning = false) }
            return false
        }
        registerGnss(lm)

        runCatching {
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null) {
                Gps.health.update { h ->
                    if (h.lat != null) h
                    else h.copy(lat = last.latitude, lon = last.longitude, lastProvider = "${last.provider} (last known)")
                }
            }
        }
        return true
    }

    private fun restartUpdates() {
        val lm = locationManager ?: return
        lm.removeUpdates(listener)
        unregisterGnss(lm)
        requestUpdates(lm)
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun registerGnss(lm: LocationManager) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.registerGnssStatusCallback(ContextCompat.getMainExecutor(this), gnssCallback)
            } else {
                lm.registerGnssStatusCallback(gnssCallback, Handler(Looper.getMainLooper()))
            }
        } catch (e: Exception) {
            Log.w(TAG, "GNSS status unavailable", e)
        }
    }

    private fun unregisterGnss(lm: LocationManager) {
        runCatching { lm.unregisterGnssStatusCallback(gnssCallback) }
    }

    override fun onDestroy() {
        if (running) runCatching { unregisterReceiver(screenReceiver) }
        if (running) runCatching { unregisterReceiver(accReceiver) }
        locationManager?.let {
            it.removeUpdates(listener)
            unregisterGnss(it)
        }
        tone?.release()
        scope.cancel()
        running = false
        Live.status.value = LiveStatus(tracking = false)
        Gps.health.update { it.copy(serviceRunning = false, satellitesInView = 0, satellitesHeard = 0, satellitesUsed = 0, bestSignalDb = 0f) }
        super.onDestroy()
    }

    override fun overspeed(limitKmh: Int) {
        com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Overspeed)
    }

    override fun harsh(braking: Boolean) {
        com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Harsh)
    }

    override fun roadAlert(camera: Boolean) {
        com.baleno.companion.util.Chime.play(if (camera) com.baleno.companion.util.Chime.Kind.Camera else com.baleno.companion.util.Chime.Kind.Breaker)
    }

    override fun hundred() {
        com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Hundred)
    }

    override fun nearLimit() {
        com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Near)
    }

    override fun breakReminder(minutes: Int) {
        Notifications.alert(this, 2001, "Time for a break", "You've been driving for $minutes minutes. Take a short break.")
        com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Break)
    }

    companion object {
        private const val TAG = "TrackingService"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.baleno.companion.action.STOP_TRACKING"
        const val ACTION_RESTART = "com.baleno.companion.action.RESTART_GPS"
        private const val BOOT_WINDOW_MS = 10 * 60_000L      // started within 10 min of boot
        private const val WAKE_MIN_OFF_MS = 2 * 60_000L      // screen was off at least 2 min
        @Volatile private var welcomedThisProcess = false
        @Volatile private var lastWelcomeAt = 0L

        fun start(context: Context) = send(context, null)

        /** Re-registers GPS listeners (or starts the service if it isn't running). */
        fun restart(context: Context) = send(context, ACTION_RESTART)

        private fun send(context: Context, action: String?) {
            if (!Perms.hasLocation(context)) return
            try {
                val intent = Intent(context, TrackingService::class.java)
                if (action != null) intent.action = action
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException on Android 12+ from the background.
                Log.w(TAG, "Could not start tracking", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.startService(Intent(context, TrackingService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                Log.w(TAG, "Could not stop tracking", e)
            }
        }
    }
}
