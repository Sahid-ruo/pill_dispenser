package com.sahid.pilldispenser.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Bluetooth Classic SPP client for the HC-05.
 *
 * One request is in flight at a time. Unsolicited event lines are emitted on
 * [events]; everything else completes the pending request.
 */
class BluetoothDispenser(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestMutex = Mutex()

    private val _state = MutableStateFlow<LinkState>(LinkState.Disconnected)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DispenserEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DispenserEvent> = _events.asSharedFlow()

    @Volatile
    private var socket: BluetoothSocket? = null
    private var readerJob: Job? = null

    @Volatile
    private var pending: CompletableDeferred<JSONObject>? = null
    private var requestSequence = 0

    private val adapter: BluetoothAdapter?
        get() = (appContext.getSystemService(BluetoothManager::class.java))?.adapter

    val isBluetoothAvailable: Boolean
        get() = adapter != null

    @SuppressLint("MissingPermission")
    fun isBluetoothEnabled(): Boolean = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun bondedDevices(): List<DeviceInfo> {
        return try {
            adapter?.bondedDevices
                ?.map { DeviceInfo(it.name?.takeIf(String::isNotBlank) ?: "Unnamed device", it.address) }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        val device = try {
            adapter?.getRemoteDevice(address)
        } catch (_: Exception) {
            null
        }
        if (device == null) {
            _state.value = LinkState.Failed("Unknown Bluetooth device")
            return
        }
        scope.launch { connectTo(device) }
    }

    fun disconnect() {
        scope.launch {
            teardown()
            _state.value = LinkState.Disconnected
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectTo(device: BluetoothDevice) {
        teardown()
        _state.value = LinkState.Connecting
        try {
            val opened = openSocket(device)
            socket = opened
            _state.value = LinkState.Connected(
                name = device.name?.takeIf(String::isNotBlank) ?: device.address,
                address = device.address,
            )
            readerJob = scope.launch { readLoop(opened) }
        } catch (error: Exception) {
            teardown()
            _state.value = LinkState.Failed(friendlyConnectionError(error))
        }
    }

    @SuppressLint("MissingPermission")
    private fun openSocket(device: BluetoothDevice): BluetoothSocket {
        runCatching { adapter?.cancelDiscovery() }

        val primary = device.createRfcommSocketToServiceRecord(SPP_UUID)
        try {
            primary.connect()
            return primary
        } catch (first: Exception) {
            runCatching { primary.close() }
            // Some HC-05 modules reject the SPP UUID lookup. Channel 1 works on
            // those units, and this call is harmless when the first path works.
            val fallback = runCatching {
                device.javaClass
                    .getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            }.getOrNull() ?: throw first
            try {
                fallback.connect()
                return fallback
            } catch (second: Exception) {
                runCatching { fallback.close() }
                throw second
            }
        }
    }

    private suspend fun readLoop(link: BluetoothSocket) {
        try {
            link.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    if (ProtocolCodec.isEvent(json)) {
                        _events.emit(ProtocolCodec.parseEvent(json))
                    } else {
                        pending?.complete(json)
                    }
                }
            }
        } catch (_: Exception) {
            // Closing the socket or losing the HC-05 lands here.
        } finally {
            if (socket === link) {
                teardown()
                _state.value = LinkState.Disconnected
            }
        }
    }

    suspend fun getStatus(): DeviceStatus = ProtocolCodec.parseStatus(request("GET_STATUS"))

    suspend fun getSchedules(): List<Schedule> =
        ProtocolCodec.parseSchedules(request("GET_SCHEDULES"))

    suspend fun getHistory(limit: Int = 32): List<HistoryEvent> =
        ProtocolCodec.parseHistory(request("GET_HISTORY") { put("limit", limit.coerceIn(1, 32)) })

    suspend fun setTime(dateTime: LocalDateTime) {
        request("SET_TIME") { put("datetime", ISO_FORMAT.format(dateTime.withNano(0))) }
    }

    suspend fun addSchedule(
        name: String,
        hour: Int,
        minute: Int,
        daysMask: Int,
        enabled: Boolean,
    ) {
        request("ADD_MEDICINE") {
            put("name", name.trim())
            put("hour", hour)
            put("minute", minute)
            put("days_mask", daysMask)
            put("enabled", enabled)
        }
    }

    suspend fun updateSchedule(
        id: Int,
        name: String,
        hour: Int,
        minute: Int,
        daysMask: Int,
        enabled: Boolean,
    ) {
        request("UPDATE_MEDICINE") {
            put("id", id)
            put("name", name.trim())
            put("hour", hour)
            put("minute", minute)
            put("days_mask", daysMask)
            put("enabled", enabled)
        }
    }

    suspend fun deleteSchedule(id: Int) {
        request("DELETE_MEDICINE") { put("id", id) }
    }

    suspend fun acknowledge(id: Int? = null) {
        request("ACKNOWLEDGE") {
            if (id != null && id > 0) put("id", id)
        }
    }

    suspend fun dispense() {
        request("DISPENSE") { put("confirm", true) }
    }

    private suspend fun request(
        command: String,
        build: JSONObject.() -> Unit = {},
    ): JSONObject = withContext(Dispatchers.IO) {
        requestMutex.withLock {
            val link = socket ?: throw DispenserException("NOT_CONNECTED")
            val requestId = "a${++requestSequence}"
            val payload = ProtocolCodec.command(command, requestId, build)
            val deferred = CompletableDeferred<JSONObject>()
            pending = deferred
            try {
                link.outputStream.write((payload + "\n").toByteArray(Charsets.UTF_8))
                link.outputStream.flush()
                val response = withTimeoutOrNull(RESPONSE_TIMEOUT_MS) { deferred.await() }
                    ?: throw DispenserException("TIMEOUT")
                if (!response.optBoolean("ok", false)) {
                    throw DispenserException(response.optString("error", "UNKNOWN_ERROR"))
                }
                response
            } finally {
                if (pending === deferred) pending = null
            }
        }
    }

    private fun teardown() {
        pending?.completeExceptionally(IOException("Disconnected"))
        pending = null
        readerJob?.cancel()
        readerJob = null
        val link = socket
        socket = null
        runCatching { link?.close() }
    }

    fun close() {
        teardown()
        scope.cancel()
        _state.value = LinkState.Disconnected
    }

    private fun friendlyConnectionError(error: Exception): String = when (error) {
        is SecurityException -> "Bluetooth permission denied"
        is IOException -> "Could not connect. Check that the HC-05 is powered and paired."
        else -> error.message ?: "Could not connect to the dispenser"
    }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        val ISO_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
        const val RESPONSE_TIMEOUT_MS = 8_000L
    }
}
