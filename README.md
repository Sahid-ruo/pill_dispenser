# Smart Medicine Pill Dispenser

Arduino UNO-based medicine reminder and dispenser with an HC-05 Bluetooth link
and a future Android companion app.

> **Prototype only.** This is not a medically validated device. Test dispensing
> with inert objects only, never real medication, until the mechanism, timing,
> and failure behavior have been verified.

## Current architecture

- **Arduino UNO** runs the schedule, RTC, servo, buzzer, and button independently.
- **DS3231 RTC** keeps local date/time on I2C.
- **HC-05** provides Bluetooth Classic SPP for the Android app.
- **SG90-style servo** operates the dispenser mechanism.
- **Buzzer and push button** provide local reminder and acknowledgement.
- The Android app is a management/status client. It does not replace the
  standalone Arduino schedule.

The earlier README mentioned a NodeMCU V3 and LCD. That is not part of the
current firmware. Update the hardware description if those parts are still in
the build.

## Status

- [x] Phase 1: Arduino UNO firmware
- [ ] Phase 1: Hardware bench testing
- [ ] Phase 2: Android application
- [ ] Phase 3: Android/Arduino integration
- [ ] Phase 4: Reliability and safety review
- [ ] Phase 5: End-to-end testing

## Repository layout

```
firmware/smart_dispenser/   Arduino UNO sketch
docs/wiring.md              Pin map and power/wiring notes
docs/protocol.md            Bluetooth JSON protocol
docs/testing.md             Bench test checklist and commands
```

## Build

Install these Arduino libraries:

- RTClib 2.1.4 or newer
- ArduinoJson 7.4.x
- Servo 1.3.0 or newer (bundled with many Arduino installs)

Using `arduino-cli`:

```bash
arduino-cli core install arduino:avr
arduino-cli lib install RTClib ArduinoJson Servo
arduino-cli compile --fqbn arduino:avr:uno firmware/smart_dispenser
arduino-cli upload -p /dev/ttyACM0 --fqbn arduino:avr:uno firmware/smart_dispenser
```

Open the Serial Monitor at **115200 baud** for boot status and debug events.
The HC-05 serial link runs at **9600 baud**.

## Configuration

Edit `firmware/smart_dispenser/Config.h` before testing:

- `SERVO_REST_ANGLE`, `SERVO_DISPENSE_ANGLE`
- `SERVO_MOVE_MS`, `SERVO_HOLD_MS`, `SERVO_RETURN_MS`
- `BUZZER_ACTIVE` (`1` active buzzer, `0` passive buzzer)
- `BUTTON_USE_PULLUP` (`0` for 5V + 10k pull-down, `1` for D10-to-GND)
- `AUTO_DISPENSE_ON_REMINDER` (`1` dispense at reminder time, `0` buzz only)

Do not change pin assignments without updating `docs/wiring.md`.

## Known limitations

- **Single-bin mechanism assumed.** Every schedule releases from the same
  compartment. A multi-compartment carousel is not supported by this firmware.
- **No pill-taken sensor.** `DISPENSED` means the servo cycle ran and
  `ACKNOWLEDGED` means the reminder was acknowledged. Neither proves the
  patient swallowed a dose.
- **Auto-dispense is irreversible.** With `AUTO_DISPENSE_ON_REMINDER 1` the
  item drops at reminder time. Acknowledging later only silences the buzzer.
  Use `AUTO_DISPENSE_ON_REMINDER 0` for buzz-only operation.
- **Local time only.** No timezone or DST handling. The Android app must send
  local `YYYY-MM-DDTHH:MM:SS`.
- **Tight memory.** Firmware uses about 95% of flash and 78% of SRAM. Adding
  features may not fit on an UNO; an update will need code removal or a
  larger board.
- **EEPROM limits.** 10 schedules, 32 history events, 16-character names.
- **No link security.** HC-05 pairing is the only protection; the JSON protocol
  has no authentication or encryption.
- **5-minute reminder timeout.** An unacknowledged reminder logs `MISSED` and
  stops buzzing. It does not retry or escalate.
- **Servo timing is a starting point.** The default angles and durations must
  be calibrated against the real mechanism.

