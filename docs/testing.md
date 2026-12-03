# Bench test checklist

Test with **inert objects only** (beads, empty capsules) until the mechanism and
timing are proven. Do not put real medicine in the dispenser during bring-up.

## 1. Build and flash

```bash
arduino-cli core install arduino:avr
arduino-cli lib install RTClib ArduinoJson Servo
arduino-cli compile --fqbn arduino:avr:uno firmware/smart_dispenser
arduino-cli upload -p /dev/ttyACM0 --fqbn arduino:avr:uno firmware/smart_dispenser
```

Expected result: compile succeeds with a "Low memory available" warning. That
warning is expected on the UNO; static RAM is about 77% used. If the board
resets during Bluetooth replies, see Troubleshooting.

## 2. Power-up without Bluetooth

Open Serial Monitor at **115200**.

- [ ] Banner prints firmware version.
- [ ] `RTC: OK <time>` or a clear RTC error.
- [ ] `Storage: OK` (or `RECOVERED` on first boot).
- [ ] `Schedules: 0` on a fresh board.
- [ ] No reset loop when the servo is idle.
- [ ] Serial heartbeat prints once per minute.

If RTC says `INVALID`, the battery was lost or the time was never set. That is
expected on a new DS3231; set it in step 5.

## 3. Button

Default wiring is 5 V through the button into D10 with a 10 kΩ pull-down.

- [ ] Serial does not show repeated button events while idle.
- [ ] Pressing the button once logs exactly one acknowledgement when a reminder
      is active. With no reminder, nothing happens.
- [ ] Holding the button does not produce a stream of events.

If presses are inverted, stop and re-check the wiring. Do not flip
`BUTTON_USE_PULLUP` to compensate for a wiring mistake.

## 4. Buzzer

- [ ] Buzzer beeps in a 3-beep pattern when a reminder starts.
- [ ] Buzzer stops when the button is pressed or `ACKNOWLEDGE` is sent.
- [ ] Buzzer is silent when no reminder is active.
- [ ] If the buzzer is passive (no beep, only a click), set
      `BUZZER_ACTIVE 0` and rebuild.

## 5. Servo and mechanism

Disconnect the dispenser load for the first servo test so a wrong angle cannot
jam the mechanism.

- [ ] Servo moves from rest angle to dispense angle and back on a manual
      dispense.
- [ ] Movement is smooth, with no buzzing/stalling at either endpoint.
- [ ] Rest position leaves the dispenser closed.
- [ ] Dispense position releases exactly one item.
- [ ] Servo returns fully; no item is left half-released.

Tune in `Config.h`:

- `SERVO_REST_ANGLE`, `SERVO_DISPENSE_ANGLE` — endpoints.
- `SERVO_MOVE_MS`, `SERVO_HOLD_MS`, `SERVO_RETURN_MS` — slower is safer for a
  jam-prone mechanism.
- `SERVO_DETACH_WHEN_IDLE` — set `0` if the mechanism drifts when detached.

Then repeat with the load connected. Run at least 20 cycles and check for jams,
double releases, and missed releases.

## 6. Bluetooth link

Pair the HC-05 from a phone (PIN usually `1234` or `0000`) and use a serial
terminal app such as "Serial Bluetooth Terminal". Enable "newline" at the end
of each message.

- [ ] `{"command":"PING"}` returns `pong`-style JSON with `uptime_ms`.
- [ ] `{"command":"GET_STATUS"}` returns valid JSON.
- [ ] Status reports `rtc_present`, `rtc_valid`, `schedules`, and `servo`.
- [ ] Response arrives within about a second.
- [ ] Sending garbage returns `INVALID_JSON` and the link keeps working.
- [ ] A line longer than 134 characters returns `LINE_TOO_LONG`.

## 7. Set time

```json
{"command":"SET_TIME","request_id":"t1","datetime":"2026-12-03T14:30:00"}
```

- [ ] Response has `"updated":true` the first time.
- [ ] Repeating the same time within 2 seconds returns `"updated":false`.
- [ ] `GET_TIME` matches the phone clock (local time, no timezone offset).
- [ ] Unplug and replug USB. Time survives if the CR2032 is installed.
- [ ] Remove the coin cell for a minute, replug, and confirm the firmware
      reports the RTC as invalid instead of silently using wrong time.

## 8. Schedules

```json
{"command":"ADD_MEDICINE","request_id":"m1","name":"TestA","hour":14,"minute":35,"days_mask":127,"enabled":true}
```

- [ ] Response returns an `id`.
- [ ] `GET_SCHEDULES` shows the schedule with the correct `days_mask`.
- [ ] Duplicate add (same name, time, days) returns `DUPLICATE_SCHEDULE`.
- [ ] `hour: 24` returns `INVALID_TIME`.
- [ ] `days_mask: 0` returns `INVALID_DAYS`.
- [ ] An empty name returns `INVALID_NAME`.
- [ ] Adding an 11th schedule returns `SCHEDULE_LIMIT`.
- [ ] `UPDATE_MEDICINE` changes the time.
- [ ] `DELETE_MEDICINE` removes it.

Test the weekday mask: set a schedule for today only, confirm it fires; set one
for tomorrow only, confirm it does not fire today.

## 9. Reminder and dispense

Set a schedule two minutes ahead with `AUTO_DISPENSE_ON_REMINDER 1`.

- [ ] At the scheduled minute, an unsolicited `REMINDER` event appears.
- [ ] Buzzer starts.
- [ ] Servo runs one dispense cycle and an item is released.
- [ ] `DISPENSED` event appears.
- [ ] Button press or `ACKNOWLEDGE` stops the buzzer and logs `ACKNOWLEDGED`.
- [ ] The schedule does not fire twice in the same minute.
- [ ] After 5 minutes without acknowledgement, `MISSED` is logged and the
      buzzer stops.
- [ ] Rebuild with `AUTO_DISPENSE_ON_REMINDER 0`: reminder and buzzer still
      work, but the servo does not move.

Clarify the intended behavior with the patient/caregiver: with auto-dispense on,
acknowledging the reminder does not put the pill back. If that is unacceptable,
use buzz-only mode and dispense manually.

## 10. Manual dispense

```json
{"command":"DISPENSE","request_id":"d1","confirm":true}
```

- [ ] Without `confirm` the response is `CONFIRMATION_REQUIRED` and the servo
      does not move.
- [ ] With `confirm:true` the servo runs one cycle.
- [ ] Sending the same `request_id` again within 30 seconds returns
      `"duplicate":true,"dispensed":false` and does not move the servo.
- [ ] A new `request_id` within 10 seconds returns `DISPENSE_COOLDOWN`.
- [ ] Sending `DISPENSE` while the servo is running returns `BUSY`.

## 11. Persistence and recovery

- [ ] Add two schedules, unplug USB for 10 seconds, replug. Schedules survive.
- [ ] The last-fired minute survives a power cycle, so a schedule does not fire
      twice after a reset in the same minute.
- [ ] History survives a power cycle.
- [ ] While powered, erase the EEPROM and reset. Firmware reports
      `Storage: RECOVERED`, resets data, and continues working.

Erasing EEPROM (optional, advanced):

```bash
arduino-cli monitor -p /dev/ttyACM0 -b 115200
# or use a separate sketch that writes 0xFF to all EEPROM addresses
```

## 12. History

```json
{"command":"GET_HISTORY","request_id":"h1","limit":10}
```

- [ ] Events appear newest first.
- [ ] Types are `REMINDER`, `DISPENSED`, `ACKNOWLEDGED`, `MISSED`,
      `MANUAL_DISPENSE`, `TIME_SET`, `SCHEDULE_CHANGED`, `BOOT`.
- [ ] `limit` above 32 is capped at the 32 stored events.
- [ ] Event delivery continues after Bluetooth reconnects.

## 13. Power and reset stress

- [ ] Move the servo while Bluetooth is streaming a status reply. No reset.
- [ ] Dispense 10 times in a row with pauses. No reset and no skipped cycle.
- [ ] Power the UNO from USB while the servo has its own 5 V supply. Common
      ground connected. No reset during movement.
- [ ] Disconnect and reconnect the HC-05 while powered. Firmware keeps running
      standalone.

## Troubleshooting

| Symptom | First check |
|---|---|
| No serial output | 115200 baud, correct port, board powered |
| `RTC: NOT FOUND` | A4/A5 wiring, 5 V/GND, I2C address 0x68 |
| RTC resets to invalid | CR2032 missing or dead; OSF flag stays set until `SET_TIME` |
| Servo jitters or board resets | Separate 5 V supply, common ground, supply current |
| Servo does not move | D8 signal, `AUTO_DISPENSE_ON_REMINDER`, `DISPENSE` with `confirm:true` |
| Button does nothing | 10 kΩ pull-down present; pressed level matches config |
| HC-05 no reply | HC-05 TXD → D2, RXD → D3 through divider; 9600 baud |
| Reply is garbage | Baud rate, common ground, HC-05 in data mode not AT mode |
| `LINE_TOO_LONG` | Shorten `request_id` (max 12) or name (max 16) |
| Random resets when replying | Lower `MAX_LINE_LEN`/history, or reduce debug output |

## Pass criteria for Phase 1

Phase 1 is complete when, for at least 24 hours of bench running:

1. No missed scheduled reminders.
2. No duplicate dispense from the same schedule or the same request ID.
3. No reset during normal operation.
4. Time survives a power cycle.
5. Every dispense event is logged and reported.
6. The mechanism releases exactly one item per cycle, 20 cycles in a row.
7. Bluetooth reconnects do not disturb the standalone schedule.

Until these pass, do not start the Android app.
