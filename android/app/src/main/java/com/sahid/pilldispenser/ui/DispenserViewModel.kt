package com.sahid.pilldispenser.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sahid.pilldispenser.data.BluetoothDispenser
import com.sahid.pilldispenser.data.DeviceInfo
import com.sahid.pilldispenser.data.DeviceStatus
import com.sahid.pilldispenser.data.DispenserEvent
import com.sahid.pilldispenser.data.DispenserException
import com.sahid.pilldispenser.data.HistoryEvent
import com.sahid.pilldispenser.data.LinkState
import com.sahid.pilldispenser.data.ProtocolCodec
import com.sahid.pilldispenser.data.Schedule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime

class DispenserViewModel(application: Application) : AndroidViewModel(application) {
    private val bluetooth = BluetoothDispenser(application)

    val isBluetoothAvailable: Boolean get() = bluetooth.isBluetoothAvailable

    var linkState by mutableStateOf<LinkState>(LinkState.Disconnected)
        private set
    var status by mutableStateOf<DeviceStatus?>(null)
        private set
    var schedules by mutableStateOf<List<Schedule>>(emptyList())
        private set
    var history by mutableStateOf<List<HistoryEvent>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var lastSynced by mutableStateOf<LocalDateTime?>(null)
        private set

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            var previous: LinkState = LinkState.Disconnected
            bluetooth.state.collect { next ->
                linkState = next
                when (next) {
                    is LinkState.Connected -> refreshAll(silent = true)
                    is LinkState.Failed -> _messages.tryEmit(next.message)
                    is LinkState.Disconnected -> {
                        status = null
                        if (previous is LinkState.Connected) {
                            _messages.tryEmit("Disconnected from the dispenser")
                        }
                    }
                    LinkState.Connecting -> Unit
                }
                previous = next
            }
        }

        viewModelScope.launch {
            bluetooth.events.collect { event -> onDispenserEvent(event) }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (linkState is LinkState.Connected && !busy) {
                    refreshStatus(silent = true)
                    refreshHistory(silent = true)
                }
            }
        }
    }

    fun bluetoothEnabled(): Boolean = bluetooth.isBluetoothEnabled()

    fun bondedDevices(): List<DeviceInfo> = bluetooth.bondedDevices()

    fun connect(address: String) {
        status = null
        schedules = emptyList()
        history = emptyList()
        lastSynced = null
        bluetooth.connect(address)
    }

    fun disconnect() = bluetooth.disconnect()

    fun refresh() {
        viewModelScope.launch {
            if (busy) return@launch
            busy = true
            try {
                if (!refreshAll(silent = false)) {
                    _messages.emit("Could not refresh the dispenser")
                }
            } finally {
                busy = false
            }
        }
    }

    fun syncTime() = runAction {
        bluetooth.setTime(LocalDateTime.now())
        refreshStatus(silent = true)
        "Dispenser time synced to this phone"
    }

    fun acknowledgeReminder() = runAction {
        bluetooth.acknowledge(status?.reminderId?.takeIf { it > 0 })
        refreshStatus(silent = true)
        refreshHistory(silent = true)
        "Reminder acknowledged"
    }

    fun dispenseNow() = runAction {
        bluetooth.dispense()
        refreshStatus(silent = true)
        refreshHistory(silent = true)
        "Dispense started"
    }

    fun saveSchedule(
        existing: Schedule?,
        name: String,
        hour: Int,
        minute: Int,
        daysMask: Int,
        enabled: Boolean,
    ) = runAction {
        if (existing == null) {
            bluetooth.addSchedule(name, hour, minute, daysMask, enabled)
        } else {
            bluetooth.updateSchedule(existing.id, name, hour, minute, daysMask, enabled)
        }
        refreshSchedules(silent = true)
        refreshStatus(silent = true)
        if (existing == null) "Schedule added" else "Schedule updated"
    }

    fun setScheduleEnabled(schedule: Schedule, enabled: Boolean) = runAction {
        bluetooth.updateSchedule(
            schedule.id,
            schedule.name,
            schedule.hour,
            schedule.minute,
            schedule.daysMask,
            enabled,
        )
        refreshSchedules(silent = true)
        refreshStatus(silent = true)
        if (enabled) "Schedule enabled" else "Schedule paused"
    }

    fun deleteSchedule(schedule: Schedule) = runAction {
        bluetooth.deleteSchedule(schedule.id)
        refreshSchedules(silent = true)
        refreshStatus(silent = true)
        refreshHistory(silent = true)
        "Schedule deleted"
    }

    fun scheduleName(id: Int): String =
        schedules.firstOrNull { it.id == id }?.name ?: ""

    fun nextDose(now: LocalDateTime = LocalDateTime.now()) =
        ProtocolCodec.nextDose(schedules, now)

    private fun onDispenserEvent(event: DispenserEvent) {
        val name = scheduleName(event.scheduleId)
        val message = when (event.type) {
            "REMINDER" -> if (name.isBlank()) "Reminder active" else "Reminder: $name"
            "MISSED" -> if (name.isBlank()) "Reminder missed" else "Missed: $name"
            "DISPENSED" -> if (name.isBlank()) "Dose dispensed" else "Dispensed: $name"
            "MANUAL_DISPENSE" -> "Manual dispense completed"
            else -> ProtocolCodec.eventLabel(event.type)
        }
        _messages.tryEmit(message)
        viewModelScope.launch {
            refreshStatus(silent = true)
            refreshHistory(silent = true)
        }
    }

    private fun runAction(block: suspend () -> String?) {
        viewModelScope.launch {
            if (busy) return@launch
            busy = true
            try {
                block()?.let { _messages.emit(it) }
            } catch (error: Exception) {
                _messages.emit(friendlyError(error))
            } finally {
                busy = false
            }
        }
    }

    private suspend fun refreshAll(silent: Boolean): Boolean {
        val statusOk = refreshStatus(silent)
        val schedulesOk = refreshSchedules(silent)
        val historyOk = refreshHistory(silent)
        if (statusOk && schedulesOk && historyOk) {
            lastSynced = LocalDateTime.now()
            return true
        }
        return false
    }

    private suspend fun refreshStatus(silent: Boolean): Boolean = try {
        status = bluetooth.getStatus()
        true
    } catch (error: Exception) {
        if (!silent) _messages.emit(friendlyError(error))
        false
    }

    private suspend fun refreshSchedules(silent: Boolean): Boolean = try {
        schedules = bluetooth.getSchedules()
        true
    } catch (error: Exception) {
        if (!silent) _messages.emit(friendlyError(error))
        false
    }

    private suspend fun refreshHistory(silent: Boolean): Boolean = try {
        history = bluetooth.getHistory()
        true
    } catch (error: Exception) {
        if (!silent) _messages.emit(friendlyError(error))
        false
    }

    private fun friendlyError(error: Exception): String {
        if (error is DispenserException) {
            return when (error.errorCode) {
                "NOT_CONNECTED" -> "Not connected to the dispenser"
                "TIMEOUT" -> "The dispenser did not reply. Check the HC-05 link."
                "BUSY" -> "The dispenser is busy"
                "DISPENSE_COOLDOWN" -> "Wait a few seconds before dispensing again"
                "DUPLICATE_REQUEST" -> "That request was already sent"
                "DUPLICATE_SCHEDULE" -> "That exact schedule already exists"
                "SCHEDULE_LIMIT" -> "The dispenser holds at most 10 schedules"
                "SCHEDULE_NOT_FOUND" -> "That schedule no longer exists"
                "NO_ACTIVE_REMINDER" -> "No reminder is active"
                "INVALID_NAME" -> "Use a name between 1 and 16 characters"
                "INVALID_TIME" -> "The dispenser rejected that time"
                "INVALID_DAYS" -> "Choose at least one day"
                "RTC_UNAVAILABLE_OR_INVALID_TIME" -> "The dispenser clock is not available"
                "OUT_OF_MEMORY" -> "The dispenser ran out of memory for that request"
                else -> error.errorCode.replace('_', ' ').lowercase()
                    .replaceFirstChar { it.uppercase() }
            }
        }
        return error.message ?: "Something went wrong"
    }

    override fun onCleared() {
        bluetooth.close()
        super.onCleared()
    }

    private companion object {
        const val POLL_INTERVAL_MS = 5_000L
    }
}
