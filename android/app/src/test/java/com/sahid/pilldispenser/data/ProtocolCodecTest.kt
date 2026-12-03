package com.sahid.pilldispenser.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ProtocolCodecTest {

    @Test
    fun commandCarriesRequestIdAndPayload() {
        val line = ProtocolCodec.command("ADD_MEDICINE", "a7") {
            put("name", "Metformin")
            put("hour", 8)
            put("minute", 5)
            put("days_mask", 127)
            put("enabled", true)
        }
        val json = JSONObject(line)
        assertEquals("ADD_MEDICINE", json.getString("command"))
        assertEquals("a7", json.getString("request_id"))
        assertEquals("Metformin", json.getString("name"))
        assertEquals(8, json.getInt("hour"))
        assertEquals(5, json.getInt("minute"))
        assertEquals(127, json.getInt("days_mask"))
        assertTrue(json.getBoolean("enabled"))
    }

    @Test
    fun parsesStatus() {
        val json = JSONObject(
            """
            {"ok":true,"command":"GET_STATUS","fw":"1.0.0","rtc_present":true,
             "rtc_valid":true,"time":"2026-12-03T14:30:00","reminder_active":true,
             "reminder_id":2,"reminder_name":"Metformin","schedules":3,
             "servo":"idle","storage_ok":true,"storage_recovered":false,"link":"active"}
            """.trimIndent(),
        )
        val status = ProtocolCodec.parseStatus(json)
        assertEquals("1.0.0", status.firmware)
        assertTrue(status.rtcPresent)
        assertTrue(status.rtcValid)
        assertEquals("2026-12-03T14:30:00", status.time)
        assertTrue(status.reminderActive)
        assertEquals(2, status.reminderId)
        assertEquals("Metformin", status.reminderName)
        assertEquals(3, status.scheduleCount)
        assertEquals("idle", status.servo)
        assertTrue(status.storageOk)
    }

    @Test
    fun parsesSchedules() {
        val json = JSONObject(
            """
            {"ok":true,"command":"GET_SCHEDULES","schedules":[
              {"id":1,"name":"Metformin","hour":8,"minute":0,"days_mask":62,"enabled":true},
              {"id":2,"name":"Vitamin D","hour":20,"minute":30,"days_mask":65,"enabled":false}
            ]}
            """.trimIndent(),
        )
        val schedules = ProtocolCodec.parseSchedules(json)
        assertEquals(2, schedules.size)
        assertEquals("Metformin", schedules[0].name)
        assertEquals(listOf(1, 2, 3, 4, 5), schedules[0].days)
        assertEquals("08:00", schedules[0].timeLabel)
        assertEquals("20:30", schedules[1].timeLabel)
        assertEquals(false, schedules[1].enabled)
    }

    @Test
    fun parsesHistoryAndEvents() {
        val history = ProtocolCodec.parseHistory(
            JSONObject(
                """
                {"ok":true,"command":"GET_HISTORY","events":[
                  {"seq":42,"time":"2026-12-03T08:00:04","type":"DISPENSED","schedule_id":2}
                ]}
                """.trimIndent(),
            ),
        )
        assertEquals(1, history.size)
        assertEquals(42, history[0].sequence)
        assertEquals("DISPENSED", history[0].type)
        assertEquals(2, history[0].scheduleId)

        val event = ProtocolCodec.parseEvent(
            JSONObject(
                """{"event":"REMINDER","schedule_id":2,"time":"2026-12-03T08:00:03","seq":41}""",
            ),
        )
        assertEquals("REMINDER", event.type)
        assertEquals(2, event.scheduleId)
        assertEquals(41, event.sequence)
    }

    @Test
    fun buildsAndLabelsDayMasks() {
        assertEquals(127, ProtocolCodec.daysMask((0..6).toList()))
        assertEquals(62, ProtocolCodec.daysMask(listOf(1, 2, 3, 4, 5)))
        assertEquals(65, ProtocolCodec.daysMask(listOf(0, 6)))
        assertEquals("Every day", ProtocolCodec.daysLabel(127))
        assertEquals("Weekdays", ProtocolCodec.daysLabel(62))
        assertEquals("Weekends", ProtocolCodec.daysLabel(65))
        assertEquals("Sun, Wed", ProtocolCodec.daysLabel(9))
    }

    @Test
    fun nextDoseSkipsPastTimesAndUsesNextDay() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 0) // Thursday
        val weekdays = Schedule(1, "Metformin", 8, 0, 62, true)

        val next = ProtocolCodec.nextDose(listOf(weekdays), now)

        assertEquals(LocalDateTime.of(2026, 12, 4, 8, 0), next?.at)
        assertEquals("Metformin", next?.schedule?.name)
    }

    @Test
    fun nextDoseIncludesTheCurrentMinute() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 0)
        val schedule = Schedule(1, "Test", 10, 0, 127, true)
        assertEquals(now, ProtocolCodec.nextDose(listOf(schedule), now)?.at)
    }

    @Test
    fun nextDoseWrapsToNextWeekForSundayOnly() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 0) // Thursday
        val sunday = Schedule(1, "Sunday dose", 9, 0, 1, true)

        val next = ProtocolCodec.nextDose(listOf(sunday), now)

        assertEquals(LocalDateTime.of(2026, 12, 6, 9, 0), next?.at)
    }

    @Test
    fun disabledSchedulesAreIgnored() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 0)
        val paused = Schedule(1, "Paused", 11, 0, 127, false)
        assertNull(ProtocolCodec.nextDose(listOf(paused), now))
    }
}
