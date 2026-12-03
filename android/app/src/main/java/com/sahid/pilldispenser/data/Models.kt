package com.sahid.pilldispenser.data

import java.time.LocalDateTime

data class DeviceStatus(
    val firmware: String,
    val rtcPresent: Boolean,
    val rtcValid: Boolean,
    val time: String,
    val reminderActive: Boolean,
    val reminderId: Int,
    val reminderName: String,
    val scheduleCount: Int,
    val servo: String,
    val storageOk: Boolean,
    val storageRecovered: Boolean,
    val link: String,
)

data class Schedule(
    val id: Int,
    val name: String,
    val hour: Int,
    val minute: Int,
    val daysMask: Int,
    val enabled: Boolean,
) {
    val days: List<Int>
        get() = (0..6).filter { daysMask and (1 shl it) != 0 }

    val timeLabel: String
        get() = "%02d:%02d".format(hour, minute)
}

data class DispenserEvent(
    val type: String,
    val scheduleId: Int,
    val time: String,
    val sequence: Int,
)

data class HistoryEvent(
    val sequence: Int,
    val time: String,
    val type: String,
    val scheduleId: Int,
)

data class NextDose(
    val schedule: Schedule,
    val at: LocalDateTime,
)

data class DeviceInfo(
    val name: String,
    val address: String,
)

sealed interface LinkState {
    data object Disconnected : LinkState
    data object Connecting : LinkState
    data class Connected(val name: String, val address: String) : LinkState
    data class Failed(val message: String) : LinkState
}

class DispenserException(val errorCode: String) : Exception(errorCode)
