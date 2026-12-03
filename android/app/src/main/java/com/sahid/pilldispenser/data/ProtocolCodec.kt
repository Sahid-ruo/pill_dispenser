package com.sahid.pilldispenser.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

/**
 * Pure translation between the HC-05 JSON-lines protocol and app models.
 * Kept free of Android APIs so it can be unit tested on the JVM.
 */
object ProtocolCodec {
    const val MAX_NAME_LENGTH = 16
    private val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    fun command(type: String, requestId: String, build: JSONObject.() -> Unit = {}): String =
        JSONObject()
            .put("command", type)
            .put("request_id", requestId)
            .apply(build)
            .toString()

    fun isEvent(json: JSONObject): Boolean = json.has("event")

    fun parseStatus(json: JSONObject): DeviceStatus = DeviceStatus(
        firmware = json.optString("fw", "unknown"),
        rtcPresent = json.optBoolean("rtc_present", false),
        rtcValid = json.optBoolean("rtc_valid", false),
        time = json.optString("time", ""),
        reminderActive = json.optBoolean("reminder_active", false),
        reminderId = json.optInt("reminder_id", 0),
        reminderName = json.optString("reminder_name", ""),
        scheduleCount = json.optInt("schedules", 0),
        servo = json.optString("servo", "unknown"),
        storageOk = json.optBoolean("storage_ok", false),
        storageRecovered = json.optBoolean("storage_recovered", false),
        link = json.optString("link", "idle"),
    )

    fun parseSchedules(json: JSONObject): List<Schedule> {
        val array = json.optJSONArray("schedules") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::parseSchedule)
        }
    }

    fun parseSchedule(json: JSONObject): Schedule = Schedule(
        id = json.optInt("id", 0),
        name = json.optString("name", ""),
        hour = json.optInt("hour", 0),
        minute = json.optInt("minute", 0),
        daysMask = json.optInt("days_mask", 0),
        enabled = json.optBoolean("enabled", false),
    )

    fun parseHistory(json: JSONObject): List<HistoryEvent> {
        val array = json.optJSONArray("events") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            HistoryEvent(
                sequence = item.optInt("seq", 0),
                time = item.optString("time", ""),
                type = item.optString("type", "UNKNOWN"),
                scheduleId = item.optInt("schedule_id", 0),
            )
        }
    }

    fun parseEvent(json: JSONObject): DispenserEvent = DispenserEvent(
        type = json.optString("event", "UNKNOWN"),
        scheduleId = json.optInt("schedule_id", 0),
        time = json.optString("time", ""),
        sequence = json.optInt("seq", 0),
    )

    fun schedulePayload(
        name: String,
        hour: Int,
        minute: Int,
        daysMask: Int,
        enabled: Boolean,
    ): JSONObject = JSONObject()
        .put("name", name.trim())
        .put("hour", hour)
        .put("minute", minute)
        .put("days_mask", daysMask)
        .put("enabled", enabled)

    fun daysMask(days: Collection<Int>): Int = days.fold(0) { mask, day ->
        if (day in 0..6) mask or (1 shl day) else mask
    }

    fun daysLabel(mask: Int): String {
        val normalized = mask and 0x7F
        return when (normalized) {
            0x7F -> "Every day"
            0b0111110 -> "Weekdays"
            0b1000001 -> "Weekends"
            else -> (0..6)
                .filter { normalized and (1 shl it) != 0 }
                .joinToString(", ") { dayNames[it] }
        }
    }

    fun nextDose(schedules: List<Schedule>, now: LocalDateTime): NextDose? {
        for (offset in 0..7L) {
            val date = now.toLocalDate().plusDays(offset)
            val weekday = date.dayOfWeek.value % 7
            val candidate = schedules.asSequence()
                .filter { it.enabled && it.daysMask and (1 shl weekday) != 0 }
                .map { NextDose(it, date.atTime(it.hour, it.minute)) }
                .filter { !it.at.isBefore(now) }
                .minByOrNull { it.at }
            if (candidate != null) return candidate
        }
        return null
    }

    fun eventLabel(type: String): String = when (type) {
        "REMINDER" -> "Reminder"
        "DISPENSED" -> "Dispensed"
        "ACKNOWLEDGED" -> "Acknowledged"
        "MISSED" -> "Missed"
        "MANUAL_DISPENSE" -> "Manual dispense"
        "TIME_SET" -> "Time set"
        "SCHEDULE_CHANGED" -> "Schedule changed"
        "BOOT" -> "Device started"
        else -> "Event"
    }
}
