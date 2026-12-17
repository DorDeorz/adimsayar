package com.dordeorz.adimsayar.band

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.util.Log
import com.dordeorz.adimsayar.data.BandBattery
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.util.UUID

/**
 * A WearFit Pro watch (HK series) over its Nordic UART style service. No key and no pairing: it
 * subscribes to reports, asks for the fitness history and writes notifications. Used once per sync
 * ([sync], [send]) or kept open by [com.dordeorz.adimsayar.data.WearFitLive].
 */
@SuppressLint("MissingPermission")
class WearFitBand(
    private val context: Context,
    private val address: String,
) {

    private sealed interface Event {
        data class Connection(val connected: Boolean) : Event
        data class Services(val ok: Boolean) : Event
        data class Written(val ok: Boolean) : Event
        data class Changed(val uuid: UUID, val value: ByteArray) : Event
    }

    var summary: String = ""
        private set

    /** True from a finished [setUp] until the watch drops the link. */
    @Volatile
    var alive = false
        private set

    private val events = Channel<Event>(Channel.UNLIMITED)
    private var gatt: BluetoothGatt? = null
    private var control: BluetoothGattCharacteristic? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val up = status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED
            if (!up) alive = false
            events.trySend(Event.Connection(up))
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            events.trySend(Event.Services(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            events.trySend(Event.Written(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            events.trySend(Event.Written(status == BluetoothGatt.GATT_SUCCESS))
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            events.trySend(Event.Changed(characteristic.uuid, value.copyOf()))
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                events.trySend(Event.Changed(characteristic.uuid, value.copyOf()))
            }
        }
    }

    /** Connects once, reads the history since [since] and disconnects. */
    suspend fun sync(since: LocalDateTime, store: suspend (BandFile) -> Boolean): BandResult {
        val result = once { history(since, store) }
        Log.i(XiaomiBand.TAG, "wearfit: $result $summary")
        return result
    }

    /** Connects once, writes [pieces] (one notification or call) and disconnects. */
    suspend fun send(pieces: List<ByteArray>): BandResult {
        val result = once {
            val written = write(pieces)
            // Let the last write leave before the link goes down.
            delay(SETTLE_MS)
            written
        }
        Log.i(XiaomiBand.TAG, "wearfit send ${pieces.size} piece(s): $result")
        return result
    }

    private suspend fun once(block: suspend () -> BandResult): BandResult {
        val started = connect(autoConnect = false)
        if (started != BandResult.Ok) return started
        return try {
            withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
                if ((withTimeoutOrNull(STEP_TIMEOUT_MS) { next<Event.Connection>() })?.connected != true) return@withTimeoutOrNull BandResult.ConnectFailed
                val ready = setUp()
                if (ready != BandResult.Ok) ready else block()
            } ?: BandResult.Timeout
        } catch (e: SecurityException) {
            BandResult.NoPermission
        } catch (e: IllegalStateException) {
            BandResult.ConnectFailed
        } finally {
            close()
        }
    }

    /**
     * Starts the link. With [autoConnect] Android waits for the watch as long as it takes and
     * reconnects cheaply; [waitConnected] then waits for it.
     */
    fun connect(autoConnect: Boolean): BandResult {
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return BandResult.BluetoothOff
        val adapter = manager.adapter ?: return BandResult.BluetoothOff
        if (!adapter.isEnabled) return BandResult.BluetoothOff
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            return BandResult.ConnectFailed
        }
        gatt = try {
            device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            return BandResult.NoPermission
        } ?: return BandResult.ConnectFailed
        return BandResult.Ok
    }

    /** Waits until the watch is connected; false when the link failed. */
    suspend fun waitConnected(): Boolean = try {
        next<Event.Connection>().connected
    } catch (e: IllegalStateException) {
        false
    }

    /** Finds the service and subscribes to reports, once connected. */
    suspend fun setUp(): BandResult {
        delay(SETTLE_MS)
        if (!discover()) return BandResult.ConnectFailed
        val gatt = gatt ?: return BandResult.ConnectFailed
        Log.i(XiaomiBand.TAG, "wearfit services: " + gatt.services.orEmpty().joinToString { it.uuid.toString() })
        val control = find(CHAR_CONTROL) ?: return BandResult.Unsupported
        val report = find(CHAR_REPORT) ?: return BandResult.Unsupported
        gatt.setCharacteristicNotification(report, true)
        report.getDescriptor(CCCD)?.let { descriptor ->
            if (!writeDescriptor(descriptor)) return BandResult.ConnectFailed
            val written = withTimeoutOrNull(STEP_TIMEOUT_MS) { next<Event.Written>() } ?: return BandResult.Timeout
            if (!written.ok) return BandResult.ConnectFailed
        }
        this.control = control
        alive = true
        return BandResult.Ok
    }

    fun close() {
        alive = false
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        events.close()
    }

    /** Asks for the history since [since] and stores what comes back, on a set-up link. */
    suspend fun history(since: LocalDateTime, store: suspend (BandFile) -> Boolean): BandResult = guarded {
        drain()
        val control = control ?: return@guarded BandResult.ConnectFailed
        val session = WearFitSession()
        if (!write(control, session.request(since))) return@guarded BandResult.ConnectFailed

        var heard = false
        while (true) {
            val event = withTimeoutOrNull(if (heard) IDLE_MS else STEP_TIMEOUT_MS) { events.receive() } ?: break
            when (event) {
                is Event.Changed -> if (event.uuid == CHAR_REPORT) {
                    if (session.reports < LOG_REPORTS) Log.i(XiaomiBand.TAG, "wearfit report " + event.value.joinToString("") { "%02x".format(it) })
                    session.onReport(event.value)
                    if (session.hasData || session.todayTotal != null) heard = true
                }
                is Event.Connection -> if (!event.connected) {
                    if (!heard) return@guarded BandResult.ConnectFailed
                    break
                }
                else -> Unit
            }
        }
        summary = session.summary
        session.battery?.let { BandBattery.save(context, it, session.charging) }
        if (!heard) return@guarded BandResult.Timeout
        val minutes = session.minutes()
        // Zero-step reports still replace the hours they cover, so old values there go away.
        if (minutes.isNotEmpty() || session.stepRange() != null) {
            store(BandFile(XiaomiFileId(fileId(address), 0, 0, 0), minutes, hourlyOnly = true, replaceRange = session.stepRange()))
        }
        BandResult.Ok
    }

    /** Writes [pieces] in order on a set-up link, each after the one before was taken. */
    suspend fun write(pieces: List<ByteArray>): BandResult = guarded {
        drain()
        val control = control ?: return@guarded BandResult.ConnectFailed
        for (piece in pieces) {
            if (!write(control, piece)) return@guarded BandResult.ConnectFailed
            val written = withTimeoutOrNull(STEP_TIMEOUT_MS) { next<Event.Written>() } ?: return@guarded BandResult.Timeout
            if (!written.ok) return@guarded BandResult.ConnectFailed
        }
        BandResult.Ok
    }

    private suspend fun guarded(block: suspend () -> BandResult): BandResult = try {
        if (gatt == null) BandResult.ConnectFailed else block()
    } catch (e: SecurityException) {
        BandResult.NoPermission
    } catch (e: IllegalStateException) {
        BandResult.ConnectFailed
    }

    /** Drops reports the watch sent while nobody listened, keeping a lost link known through [alive]. */
    private fun drain() {
        while (events.tryReceive().isSuccess) Unit
    }

    private fun find(uuid: UUID): BluetoothGattCharacteristic? =
        gatt?.services.orEmpty().firstNotNullOfOrNull { it.getCharacteristic(uuid) }

    private suspend fun discover(): Boolean {
        repeat(DISCOVER_TRIES) {
            if (gatt?.discoverServices() == true) {
                val event = withTimeoutOrNull(DISCOVER_TIMEOUT_MS) { next<Event.Services>() }
                if (event?.ok == true) return true
            }
            if (find(CHAR_CONTROL) != null) return true
            delay(SETTLE_MS)
        }
        return false
    }

    private fun write(characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt?.writeCharacteristic(characteristic, value, characteristic.writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = value
            @Suppress("DEPRECATION")
            gatt?.writeCharacteristic(characteristic) == true
        }

    private fun writeDescriptor(descriptor: BluetoothGattDescriptor): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt?.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt?.writeDescriptor(descriptor) == true
        }

    private suspend inline fun <reified T : Event> next(): T {
        while (true) {
            val event = events.receive()
            if (event is T) return event
            if (event is Event.Connection && !event.connected) throw IllegalStateException()
        }
    }

    companion object {
        /** The file id the first builds stored every WearFit watch under; see [fileId]. */
        const val OLD_FILE_ID = 1L

        /**
         * One fixed file id per watch: each sync overwrites the hours it reads, so a corrected value
         * replaces the old one, and a second WearFit watch keeps its own rows (band hours keep the
         * largest copy per hour across file ids). Small numbers, far below the epoch-second ids of
         * Xiaomi day files.
         */
        fun fileId(address: String): Long = 2L + (address.uppercase().hashCode().toLong() and 0xFFFF)
        private val CHAR_CONTROL = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        private val CHAR_REPORT = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val TOTAL_TIMEOUT_MS = 180_000L
        private const val STEP_TIMEOUT_MS = 15_000L
        private const val IDLE_MS = 3_000L
        private const val SETTLE_MS = 600L
        private const val DISCOVER_TIMEOUT_MS = 6_000L
        private const val DISCOVER_TRIES = 3
        private const val LOG_REPORTS = 400
    }
}
