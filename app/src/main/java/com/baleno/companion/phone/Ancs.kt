package com.baleno.companion.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.UUID

/**
 * iPhone notifications through Apple's Notification Center Service (ANCS) over Bluetooth LE.
 * The head unit advertises an ANCS solicitation; you pair it from the iPhone's Bluetooth settings
 * ("Baleno"), allow notifications when iOS asks, and notifications then arrive here.
 *
 * Needs a head unit whose Bluetooth chip supports LE advertising; many aftermarket units do not,
 * and [state] then says so. No app is needed on the iPhone.
 */
@SuppressLint("MissingPermission")
object Ancs {
    private const val TAG = "Ancs"
    private val ANCS_SERVICE = UUID.fromString("7905F431-B5CE-4E99-A40F-4B1E122D00D0")
    private val NOTIFICATION_SOURCE = UUID.fromString("9FBF120D-6301-42D9-8C58-25E699A21DBD")
    private val CONTROL_POINT = UUID.fromString("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9")
    private val DATA_SOURCE = UUID.fromString("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB")
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    // A tiny service of our own so the iPhone has something to connect to.
    private val BALENO_SERVICE = UUID.fromString("6b0a5e2c-3f41-4c6e-9b7d-1a2b3c4d5e70")

    enum class State(val label: String) {
        OFF("Off"),
        UNSUPPORTED("This head unit can't advertise Bluetooth LE, so iPhone notifications aren't possible"),
        ADVERTISING("Ready: pair \"Baleno\" from the iPhone's Bluetooth settings"),
        CONNECTED("iPhone connected"),
    }

    val state = MutableStateFlow(State.OFF)
    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var gattServer: BluetoothGattServer? = null
    private var gatt: BluetoothGatt? = null
    private var controlPoint: BluetoothGattCharacteristic? = null
    private val pendingDescriptors = ArrayDeque<BluetoothGattDescriptor>()
    private val pendingUids = ArrayDeque<ByteArray>()
    private var fetching: ByteArray? = null
    private val buffer = ByteArrayOutputStream()
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val ctx = context.applicationContext
        appContext = ctx
        handler.post {
            try {
                val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = bm?.adapter
                val advertiser = adapter?.bluetoothLeAdvertiser
                if (adapter == null || !adapter.isEnabled || advertiser == null || !adapter.isMultipleAdvertisementSupported) {
                    state.value = State.UNSUPPORTED
                    started = false
                    return@post
                }
                gattServer = bm.openGattServer(ctx, serverCallback)?.also { srv ->
                    srv.addService(BluetoothGattService(BALENO_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY))
                }
                runCatching { adapter.name = adapter.name ?: "Baleno" }
                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                    .setConnectable(true)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                    .build()
                val data = AdvertiseData.Builder().setIncludeDeviceName(false).apply {
                    if (Build.VERSION.SDK_INT >= 31) addServiceSolicitationUuid(ParcelUuid(ANCS_SERVICE))
                    else addServiceUuid(ParcelUuid(BALENO_SERVICE))
                }.build()
                val scan = AdvertiseData.Builder().setIncludeDeviceName(true).build()
                advertiser.startAdvertising(settings, data, scan, advertiseCallback)
            } catch (e: Exception) {
                Log.w(TAG, "ANCS start failed", e)
                state.value = State.UNSUPPORTED
                started = false
            }
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) { state.value = State.ADVERTISING }
        override fun onStartFailure(errorCode: Int) {
            Log.w(TAG, "Advertising failed: $errorCode")
            state.value = State.UNSUPPORTED
            started = false
        }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && gatt == null) {
                handler.postDelayed({ connectClient(device) }, 600)
            }
        }
    }

    private fun connectClient(device: BluetoothDevice) {
        val ctx = appContext ?: return
        if (device.bondState == BluetoothDevice.BOND_NONE) runCatching { device.createBond() }
        gatt = device.connectGatt(ctx, false, clientCallback)
    }

    private val clientCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                handler.post { g.discoverServices() }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runCatching { g.close() }
                gatt = null
                controlPoint = null
                PhoneLink.notifications.value = PhoneLink.notifications.value.filter { it.source != "iphone" }
                if (PhoneLink.status.value?.source == "iphone") PhoneLink.status.value = null
                state.value = if (started) State.ADVERTISING else State.OFF
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(ANCS_SERVICE)
            if (svc == null) {
                Log.i(TAG, "No ANCS on this device (not an iPhone, or not paired yet)")
                return
            }
            controlPoint = svc.getCharacteristic(CONTROL_POINT)
            state.value = State.CONNECTED
            PhoneLink.status.value = PhoneStatus(name = g.device.name ?: "iPhone", source = "iphone")
            // Subscribe to Data Source first, then Notification Source (one descriptor write at a time).
            pendingDescriptors.clear()
            for (id in listOf(DATA_SOURCE, NOTIFICATION_SOURCE)) {
                val c = svc.getCharacteristic(id) ?: continue
                g.setCharacteristicNotification(c, true)
                c.getDescriptor(CCCD)?.let { pendingDescriptors.add(it) }
            }
            writeNextDescriptor(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && descriptor.characteristic.uuid == NOTIFICATION_SOURCE) {
                // iOS requires encryption: bonding pops up on the iPhone, then we retry.
                handler.postDelayed({ pendingDescriptors.add(descriptor); writeNextDescriptor(g) }, 2_000)
                return
            }
            writeNextDescriptor(g)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val value = c.value ?: return
            when (c.uuid) {
                NOTIFICATION_SOURCE -> onNotificationSource(g, value)
                DATA_SOURCE -> onDataSource(value)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) { fetching = null; fetchNext(g) }
        }
    }

    @Suppress("DEPRECATION")
    private fun writeNextDescriptor(g: BluetoothGatt) {
        val d = pendingDescriptors.poll() ?: return
        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        g.writeDescriptor(d)
    }

    private fun onNotificationSource(g: BluetoothGatt, v: ByteArray) {
        if (v.size < 8) return
        val event = v[0].toInt()
        val flags = v[1].toInt()
        val uid = v.copyOfRange(4, 8)
        val id = "ios:" + uid.joinToString("") { "%02x".format(it) }
        when (event) {
            0 -> if (flags and 0x04 == 0) { pendingUids.add(uid); fetchNext(g) }   // added (skip "pre-existing")
            2 -> PhoneLink.remove(id)                                               // removed
        }
    }

    @Suppress("DEPRECATION")
    private fun fetchNext(g: BluetoothGatt) {
        if (fetching != null) return
        val uid = pendingUids.poll() ?: return
        val cp = controlPoint ?: return
        fetching = uid
        buffer.reset()
        // GetNotificationAttributes: AppIdentifier, Title (max 64), Message (max 240)
        val cmd = byteArrayOf(0) + uid + byteArrayOf(0) + byteArrayOf(1, 64, 0) + byteArrayOf(3, 240.toByte(), 0)
        cp.value = cmd
        g.writeCharacteristic(cp)
    }

    private fun onDataSource(v: ByteArray) {
        buffer.write(v)
        val data = buffer.toByteArray()
        if (data.size < 5 || data[0].toInt() != 0) return
        // Parse: cmd(1) uid(4) then [attrId(1) len(2 LE) value]...
        val attrs = HashMap<Int, String>()
        var i = 5
        while (i + 3 <= data.size) {
            val attrId = data[i].toInt()
            val len = (data[i + 1].toInt() and 0xFF) or ((data[i + 2].toInt() and 0xFF) shl 8)
            if (i + 3 + len > data.size) return                 // wait for the rest
            attrs[attrId] = String(data, i + 3, len, Charsets.UTF_8)
            i += 3 + len
        }
        if (attrs.size < 3) return
        val uid = data.copyOfRange(1, 5)
        val bundle = attrs[0].orEmpty()
        PhoneLink.post(
            PhoneNotif(
                id = "ios:" + uid.joinToString("") { "%02x".format(it) },
                pkg = bundle,
                app = appName(bundle),
                title = attrs[1].orEmpty(),
                text = attrs[3].orEmpty(),
                time = System.currentTimeMillis(),
                canReply = false,
                source = "iphone",
            )
        )
        fetching = null
        buffer.reset()
        gatt?.let { fetchNext(it) }
    }

    /** iOS can't dismiss over ANCS without extra actions; we just remove it here. */
    fun dismiss(id: String) = PhoneLink.remove(id)

    private fun appName(bundle: String): String = when (bundle) {
        "net.whatsapp.WhatsApp" -> "WhatsApp"
        "com.apple.MobileSMS" -> "Messages"
        "com.apple.mobilephone" -> "Phone"
        "com.apple.mobilemail" -> "Mail"
        "com.google.Gmail" -> "Gmail"
        "com.apple.mobilecal" -> "Calendar"
        "ph.telegra.Telegraph" -> "Telegram"
        else -> bundle.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifBlank { "iPhone" }
    }

    fun stop() {
        started = false
        runCatching {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        }
        runCatching { gatt?.close() }
        runCatching { gattServer?.close() }
        gatt = null
        gattServer = null
        state.value = State.OFF
    }
}
