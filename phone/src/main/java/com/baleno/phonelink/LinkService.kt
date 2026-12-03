package com.baleno.phonelink

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.Executors

/** Shared state between the service, the notification listener and the screen. */
object Link {
    /** Must match the head-unit app (PhoneLink.SERVICE_UUID). */
    val SERVICE_UUID: UUID = UUID.fromString("6b0a5e2c-3f41-4c6e-9b7d-1a2b3c4d5e6f")
    val state = MutableStateFlow("Not connected")
    val connected = MutableStateFlow(false)
    @Volatile var writer: OutputStreamWriter? = null
    private val sender = Executors.newSingleThreadExecutor()

    fun send(j: JSONObject) {
        val w = writer ?: return
        sender.execute {
            runCatching { synchronized(w) { w.write(j.toString()); w.write("\n"); w.flush() } }
                .onFailure { Log.i("Link", "send failed: ${it.message}") }
        }
    }

    fun prefs(ctx: Context) = ctx.getSharedPreferences("link", Context.MODE_PRIVATE)
}

/**
 * Keeps a Bluetooth connection to the car's head unit open and reconnects whenever the car is
 * in range (every 15 s while not connected). Runs as a quiet foreground service.
 */
class LinkService : Service() {
    @Volatile private var running = false
    @Volatile private var socket: BluetoothSocket? = null

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { sendStatus(intent) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // With car alerts on, only the Bluetooth link stops; the service keeps checking the car.
            if (!(running && CarAlerts.enabled(this))) { stopSelf(); return START_NOT_STICKY }
            runCatching { socket?.close() }
            return START_STICKY
        }
        startInForeground()
        if (!running) {
            running = true
            androidx.core.content.ContextCompat.registerReceiver(
                this, battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            Thread({ loop() }, "LinkService").apply { isDaemon = true; start() }
            // Car alerts from Baleno Cloud (car moved / parked / low fuel), when signed in.
            Thread({
                while (running) {
                    val wait = runCatching { if (CarAlerts.enabled(this)) CarAlerts.check(this) else 60_000L }.getOrDefault(120_000L)
                    sleep(wait)
                }
            }, "CarAlerts").apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Car link", NotificationManager.IMPORTANCE_MIN))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Baleno Phone Link")
            .setContentText(Link.state.value)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        val btOk = Build.VERSION.SDK_INT < 31 || checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, if (btOk) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, n)
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        var wait = 5_000L
        while (running) {
            if (Link.prefs(this).getBoolean("paused", false)) { Link.state.value = "Paused"; sleep(10_000); continue }
            val address = Link.prefs(this).getString("device", null)
            val adapter: BluetoothAdapter? = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (address == null || adapter == null || !adapter.isEnabled) {
                Link.state.value = if (address == null) "Pick your car's head unit" else "Bluetooth is off"
                sleep(10_000); continue
            }
            try {
                val device = adapter.getRemoteDevice(address)
                Link.state.value = "Looking for ${device.name ?: "the car"}…"
                runCatching { adapter.cancelDiscovery() }
                val s = device.createRfcommSocketToServiceRecord(Link.SERVICE_UUID)
                s.connect()
                socket = s
                wait = 5_000L
                session(s, device.name ?: "car")
            } catch (e: SecurityException) {
                Link.state.value = "Allow Bluetooth permission"
                sleep(15_000)
            } catch (e: Exception) {
                // Car off / out of range / app not running on the head unit: try again soon.
                Link.state.value = "Waiting for the car"
                sleep(wait)
                wait = (wait * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun session(s: BluetoothSocket, carName: String) {
        Link.writer = OutputStreamWriter(s.outputStream, Charsets.UTF_8)
        Link.connected.value = true
        Link.state.value = "Connected to $carName"
        refreshNotification()
        Link.send(JSONObject().put("t", "hello").put("name", Build.MODEL ?: "Phone").put("v", 1))
        androidx.core.content.ContextCompat.registerReceiver(
            this, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let { sendStatus(it) }
        NotifListener.syncAll()
        // Next calendar event now and every 15 minutes while connected.
        val calendar = Thread({
            while (Link.connected.value) {
                PhoneData.nextEvent(this)?.let { Link.send(it) }
                runCatching { Thread.sleep(15 * 60_000L) }
            }
        }, "LinkCalendar").apply { isDaemon = true; start() }
        try {
            BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8)).use { r ->
                while (running) {
                    val line = r.readLine() ?: break
                    runCatching {
                        val j = JSONObject(line)
                        when (j.optString("t")) {
                            "reply" -> NotifListener.reply(j.getString("id"), j.getString("text"))
                            "dismiss" -> NotifListener.dismiss(j.getString("id"))
                            "action" -> NotifListener.action(j.getString("id"), j.getInt("index"))
                            "lookup" -> {
                                val found = PhoneData.findContact(this, j.optString("name"))
                                Link.send(
                                    JSONObject().put("t", "contact").put("req", j.optString("req"))
                                        .put("name", found?.first ?: "").put("number", found?.second ?: "")
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.i(TAG, "Car disconnected: ${e.message}")
        } finally {
            runCatching { s.close() }
            Link.writer = null
            Link.connected.value = false
            calendar.interrupt()
            Link.state.value = "Waiting for the car"
            refreshNotification()
        }
    }

    private fun sendStatus(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val net = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            else -> "Online"
        }
        if (level >= 0) {
            Link.send(JSONObject().put("t", "status").put("battery", level * 100 / scale).put("charging", plugged).put("net", net))
        }
    }

    private fun refreshNotification() = runCatching { startInForeground() }

    private fun sleep(ms: Long) = runCatching { Thread.sleep(ms) }

    override fun onDestroy() {
        running = false
        runCatching { unregisterReceiver(battery) }
        runCatching { socket?.close() }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LinkService"
        private const val CHANNEL = "link"
        const val ACTION_STOP = "com.baleno.phonelink.STOP"

        fun start(context: Context) {
            runCatching {
                val i = Intent(context, LinkService::class.java)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = Link.prefs(context)
        if ((p.getString("device", null) != null && !p.getBoolean("paused", false)) || CarAlerts.enabled(context)) LinkService.start(context)
    }
}
