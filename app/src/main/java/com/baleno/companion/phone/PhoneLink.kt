package com.baleno.companion.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.Executors

/** One notification from the phone (Android companion app or iPhone via ANCS). */
data class PhoneNotif(
    val id: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    val canReply: Boolean,
    val icon: ImageBitmap? = null,
    val source: String = "android",
    /** Android notification category: "call", "missed_call", "msg", "email", "event"… */
    val category: String = "",
    /** Titles of the notification's buttons (e.g. "Answer", "Decline", "Call back"). */
    val actions: List<String> = emptyList(),
    val ongoing: Boolean = false,
) {
    val isIncomingCall: Boolean get() = category == "call" && ongoing
    val isMissedCall: Boolean get() = category == "missed_call"
}

/** Next calendar event from the phone. */
data class CalendarEvent(val title: String, val start: Long, val location: String)

data class PhoneStatus(
    val name: String,
    val battery: Int? = null,
    val charging: Boolean = false,
    val network: String? = null,
    val source: String = "android",
)

enum class LinkState(val label: String) {
    OFF("Off"),
    UNSUPPORTED("No Bluetooth on this head unit"),
    BT_OFF("Bluetooth is off"),
    NO_PERMISSION("Bluetooth permission needed"),
    WAITING("Waiting for your phone"),
    CONNECTED("Connected"),
}

/**
 * Head-unit side of "Baleno Phone Link". The phone app connects over classic Bluetooth (RFCOMM,
 * the same radio link already used for calls and music) and streams newline-delimited JSON:
 *   phone → car: hello, status, post, remove
 *   car → phone: reply, dismiss, ping
 * Runs on its own background threads inside the tracking service and reconnects forever.
 */
object PhoneLink {
    private const val TAG = "PhoneLink"
    val SERVICE_UUID: UUID = UUID.fromString("6b0a5e2c-3f41-4c6e-9b7d-1a2b3c4d5e6f")
    private const val MAX_KEPT = 40

    val state = MutableStateFlow(LinkState.OFF)
    val status = MutableStateFlow<PhoneStatus?>(null)
    val notifications = MutableStateFlow<List<PhoneNotif>>(emptyList())
    /** New notifications only (for the slide-in toast and read-aloud). */
    val incoming = MutableSharedFlow<PhoneNotif>(extraBufferCapacity = 16)
    val nextEvent = MutableStateFlow<CalendarEvent?>(null)
    private val lookups = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Pair<String, String>?>>()

    @Volatile private var running = false
    @Volatile private var server: BluetoothServerSocket? = null
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var writer: OutputStreamWriter? = null
    private val sender = Executors.newSingleThreadExecutor()

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (running) return
        running = true
        Thread({ loop(context.applicationContext) }, "PhoneLink").apply { isDaemon = true; start() }
    }

    @SuppressLint("MissingPermission")
    private fun loop(context: Context) {
        while (running) {
            @Suppress("DEPRECATION")
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter == null) { state.value = LinkState.UNSUPPORTED; return }
            try {
                if (!adapter.isEnabled) { state.value = LinkState.BT_OFF; Thread.sleep(5_000); continue }
                val srv = adapter.listenUsingRfcommWithServiceRecord("Baleno Companion", SERVICE_UUID)
                server = srv
                if (state.value != LinkState.CONNECTED) state.value = LinkState.WAITING
                val s = srv.accept()            // blocks until the phone connects
                runCatching { srv.close() }
                server = null
                handle(s)
            } catch (e: SecurityException) {
                state.value = LinkState.NO_PERMISSION
                Thread.sleep(10_000)
            } catch (e: Exception) {
                Log.i(TAG, "Link idle: ${e.message}")
                Thread.sleep(3_000)
            }
        }
    }

    private fun handle(s: BluetoothSocket) {
        socket = s
        val w = OutputStreamWriter(s.outputStream, Charsets.UTF_8)
        writer = w
        state.value = LinkState.CONNECTED
        @SuppressLint("MissingPermission")
        val deviceName = runCatching { s.remoteDevice.name }.getOrNull() ?: "Phone"
        status.value = PhoneStatus(deviceName)
        Log.i(TAG, "Phone connected: $deviceName")
        try {
            BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8)).use { r ->
                while (running) {
                    val line = r.readLine() ?: break
                    runCatching { onMessage(JSONObject(line)) }.onFailure { Log.w(TAG, "Bad message", it) }
                }
            }
        } catch (e: Exception) {
            Log.i(TAG, "Phone disconnected: ${e.message}")
        } finally {
            runCatching { s.close() }
            socket = null
            writer = null
            status.value = null
            // Keep notifications visible after a disconnect only for a while; clear phone-sourced ones.
            notifications.update { list -> list.filter { it.source != "android" } }
            if (running) state.value = LinkState.WAITING
        }
    }

    private fun onMessage(j: JSONObject) {
        when (j.optString("t")) {
            "hello" -> status.update { (it ?: PhoneStatus("Phone")).copy(name = j.optString("name", it?.name ?: "Phone")) }
            "status" -> status.update {
                (it ?: PhoneStatus("Phone")).copy(
                    battery = if (j.has("battery")) j.getInt("battery") else it?.battery,
                    charging = j.optBoolean("charging", false),
                    network = j.optString("net").ifBlank { null },
                )
            }
            "post" -> {
                val icon = j.optString("icon").takeIf { it.isNotBlank() }?.let { b64 ->
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                val n = PhoneNotif(
                    id = j.getString("id"),
                    pkg = j.optString("pkg"),
                    app = j.optString("app", "Phone"),
                    title = j.optString("title"),
                    text = j.optString("text"),
                    time = j.optLong("time", System.currentTimeMillis()),
                    canReply = j.optBoolean("reply", false),
                    icon = icon,
                    category = j.optString("cat"),
                    actions = j.optJSONArray("actions")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                    ongoing = j.optBoolean("ongoing", false),
                )
                post(n, announce = !j.optBoolean("sync", false))
            }
            "remove" -> remove(j.getString("id"))
            "event" -> nextEvent.value = if (j.has("title")) CalendarEvent(j.getString("title"), j.getLong("start"), j.optString("where")) else null
            "contact" -> lookups.remove(j.optString("req"))?.complete(
                j.optString("number").takeIf { it.isNotBlank() }?.let { j.optString("name") to it }
            )
            "clear" -> notifications.update { list -> list.filter { it.source != "android" } }
        }
    }

    /** Adds or updates a notification (also used by the iPhone ANCS client). */
    fun post(n: PhoneNotif, announce: Boolean = true) {
        val isNew = notifications.value.none { it.id == n.id && it.text == n.text }
        notifications.update { list -> (listOf(n) + list.filter { it.id != n.id }).take(MAX_KEPT) }
        if (announce && isNew) incoming.tryEmit(n)
    }

    fun remove(id: String) = notifications.update { list -> list.filter { it.id != id } }

    fun clearAll() {
        notifications.value.filter { it.source == "android" }.forEach { send(JSONObject().put("t", "dismiss").put("id", it.id)) }
        notifications.value = emptyList()
    }

    fun dismiss(n: PhoneNotif) {
        remove(n.id)
        if (n.source == "android") send(JSONObject().put("t", "dismiss").put("id", n.id))
        else Ancs.dismiss(n.id)
    }

    /** Quick reply through the phone (Android only; uses the app's own reply action). */
    fun reply(n: PhoneNotif, text: String): Boolean {
        if (n.source != "android" || !n.canReply || writer == null) return false
        send(JSONObject().put("t", "reply").put("id", n.id).put("text", text))
        return true
    }

    /** Presses one of the notification's buttons on the phone (Answer, Decline, Call back, Mark as read…). */
    fun action(n: PhoneNotif, index: Int): Boolean {
        if (n.source != "android" || writer == null || index !in n.actions.indices) return false
        send(JSONObject().put("t", "action").put("id", n.id).put("index", index))
        return true
    }

    val connected: Boolean get() = writer != null

    /** Asks the phone to find a contact by name. Returns (display name, number), or null. */
    suspend fun lookupContact(name: String): Pair<String, String>? {
        if (writer == null) return null
        val req = System.nanoTime().toString()
        val deferred = kotlinx.coroutines.CompletableDeferred<Pair<String, String>?>()
        lookups[req] = deferred
        send(JSONObject().put("t", "lookup").put("req", req).put("name", name))
        return kotlinx.coroutines.withTimeoutOrNull(5_000) { deferred.await() }.also { lookups.remove(req) }
    }

    private fun send(j: JSONObject) {
        val w = writer ?: return
        sender.execute {
            runCatching { synchronized(w) { w.write(j.toString()); w.write("\n"); w.flush() } }
                .onFailure { Log.i(TAG, "Send failed: ${it.message}") }
        }
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        runCatching { socket?.close() }
        state.value = LinkState.OFF
    }

    /** Disconnect button: drops the phone and stops listening; its notifications are cleared. */
    fun disconnect() {
        stop()
        status.value = null
        notifications.update { list -> list.filter { it.source != "android" } }
        nextEvent.value = null
    }
}
