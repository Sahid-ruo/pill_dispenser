# Bluetooth protocol

HC-05 serial port: **9600 baud, 8N1**, no flow control.

Messages are **one JSON object per line** (`\n` terminated, `\r` ignored). The
firmware buffers at most 134 characters per line and replies with a single line.
Longer lines get `LINE_TOO_LONG`. Requests without a newline are ignored.

Every response contains `ok` and `command`. Successful requests echo
`request_id` when one was supplied.

```json
{"ok":true,"command":"GET_STATUS","request_id":"a1"}
{"ok":false,"command":"ADD_MEDICINE","request_id":"a2","error":"INVALID_TIME"}
```

`request_id` is optional, at most 12 characters. State-changing commands
(`ADD_MEDICINE`, `UPDATE_MEDICINE`, `DELETE_MEDICINE`, `DISPENSE`) remember the
last request ID for 30 seconds and reject an immediate repeat with
`DUPLICATE_REQUEST` so a lost reply cannot create a second dose.

Times are **local time**, `YYYY-MM-DDTHH:MM:SS`, no timezone or DST handling.
`days_mask` is a bitmask: bit 0 = Sunday, bit 6 = Saturday. `127` = every day.

## Events

The firmware can send unsolicited lines at any time. Clients must tolerate them
between request/response pairs.

```json
{"event":"REMINDER","schedule_id":2,"time":"2026-12-03T08:00:03","seq":41}
{"event":"DISPENSED","schedule_id":2,"time":"2026-12-03T08:00:04","seq":42}
{"event":"ACKNOWLEDGED","schedule_id":2,"time":"2026-12-03T08:00:30","seq":43}
{"event":"MISSED","schedule_id":2,"time":"2026-12-03T08:05:03","seq":44}
{"event":"MANUAL_DISPENSE","schedule_id":0,"time":"2026-12-03T09:12:00","seq":45}
```

Event names: `REMINDER`, `DISPENSED`, `ACKNOWLEDGED`, `MISSED`,
`MANUAL_DISPENSE`, `TIME_SET`, `SCHEDULE_CHANGED`, `BOOT`.

`DISPENSED` means the servo cycle ran. It does **not** mean the patient took the
medicine. `ACKNOWLEDGED` means the reminder was acknowledged, not that a dose
was taken.

## Commands

### PING

```json
{"command":"PING","request_id":"p1"}
```
```json
{"ok":true,"command":"PING","request_id":"p1","uptime_ms":123456}
```

### GET_STATUS

```json
{"command":"GET_STATUS","request_id":"s1"}
```
```json
{"ok":true,"command":"GET_STATUS","request_id":"s1","fw":"1.0.0","rtc_present":true,"rtc_valid":true,"time":"2026-12-03T14:30:00","reminder_active":false,"reminder_id":0,"reminder_name":"","schedules":3,"servo":"idle","storage_ok":true,"storage_recovered":false,"link":"active"}
```

`link` is `active` when a request was received in the last 30 seconds.

### GET_TIME

```json
{"command":"GET_TIME","request_id":"t1"}
```
```json
{"ok":true,"command":"GET_TIME","request_id":"t1","rtc_valid":true,"time":"2026-12-03T14:30:00"}
```

`time` is empty when the RTC has not been set or the battery was lost.

### SET_TIME

```json
{"command":"SET_TIME","request_id":"t2","datetime":"2026-12-03T14:30:00"}
```
```json
{"ok":true,"command":"SET_TIME","request_id":"t2","updated":true,"time":"2026-12-03T14:30:00"}
```

`updated` is false when the RTC was already within 2 seconds of the requested
time. Errors: `RTC_UNAVAILABLE_OR_INVALID_TIME`.

### ADD_MEDICINE

```json
{"command":"ADD_MEDICINE","request_id":"m1","name":"Metformin","hour":8,"minute":0,"days_mask":127,"enabled":true}
```
```json
{"ok":true,"command":"ADD_MEDICINE","request_id":"m1","id":1}
```

`name` is 1–16 printable characters. `enabled` defaults to true.
Errors: `INVALID_NAME`, `INVALID_DAYS`, `INVALID_TIME`, `DUPLICATE_SCHEDULE`
(same name, time, and days already exist), `SCHEDULE_LIMIT` (10 max),
`DUPLICATE_REQUEST`.

### UPDATE_MEDICINE

Same fields as `ADD_MEDICINE` plus `id`:

```json
{"command":"UPDATE_MEDICINE","request_id":"m2","id":1,"name":"Metformin","hour":9,"minute":0,"days_mask":127,"enabled":false}
```
```json
{"ok":true,"command":"UPDATE_MEDICINE","request_id":"m2","id":1}
```

Disabling a schedule also cancels its active reminder and pending auto-dispense.
Errors: `SCHEDULE_NOT_FOUND`, plus the same validation errors as add.

### DELETE_MEDICINE

```json
{"command":"DELETE_MEDICINE","request_id":"m3","id":1}
```
```json
{"ok":true,"command":"DELETE_MEDICINE","request_id":"m3","id":1}
```

Errors: `SCHEDULE_NOT_FOUND`.

### GET_SCHEDULES

```json
{"command":"GET_SCHEDULES","request_id":"m4"}
```
```json
{"ok":true,"command":"GET_SCHEDULES","request_id":"m4","schedules":[{"id":1,"name":"Metformin","hour":8,"minute":0,"days_mask":127,"enabled":true}]}
```

### ACKNOWLEDGE

Stops the active reminder and buzzer. `id` is optional; omit it or send `0` to
acknowledge whichever reminder is active.

```json
{"command":"ACKNOWLEDGE","request_id":"a1","id":1}
```
```json
{"ok":true,"command":"ACKNOWLEDGE","request_id":"a1","acknowledged":true,"id":1}
```

Errors: `NO_ACTIVE_REMINDER`, `INVALID_ID`.

### DISPENSE

Manual dispense. Requires `"confirm":true`; there is no default.

```json
{"command":"DISPENSE","request_id":"d1","confirm":true}
```
```json
{"ok":true,"command":"DISPENSE","request_id":"d1","accepted":true}
```

A repeated request ID within 30 seconds returns:
```json
{"ok":true,"command":"DISPENSE","request_id":"d1","duplicate":true,"dispensed":false}
```

Errors: `CONFIRMATION_REQUIRED`, `DISPENSE_COOLDOWN` (10 seconds between manual
dispenses), `BUSY` (servo already running).

The accepted response means the request was queued, not that the medicine was
taken.

### GET_HISTORY

```json
{"command":"GET_HISTORY","request_id":"h1","limit":10}
```
```json
{"ok":true,"command":"GET_HISTORY","request_id":"h1","events":[{"seq":45,"time":"2026-12-03T09:12:00","type":"MANUAL_DISPENSE","schedule_id":0}]}
```

Newest first, up to 32 stored events. `limit` defaults to 10.

## Behavior notes

- Schedule evaluation happens once per minute. A due schedule is marked as
  fired in EEPROM before the buzzer starts, so a reset in the same minute cannot
  fire it twice.
- With `AUTO_DISPENSE_ON_REMINDER 1` (default) the servo runs at reminder time.
  Acknowledging the reminder silences the buzzer but does not undo the dispense.
- Reminder timeout is 5 minutes, after which a `MISSED` event is logged and the
  buzzer stops.
- No RTC time means no schedule evaluation. Time set and manual dispense still
  work as far as the protocol allows, but history timestamps are empty.
