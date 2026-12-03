# Wiring

Arduino UNO pin map is fixed in `firmware/smart_dispenser/Config.h`. Change it
only together with this document.

| Part | Pin on part | Connects to | Notes |
|---|---|---|---|
| Servo (SG90-type) | Signal (orange) | **D8** | PWM from Servo library |
| Servo | V+ (red) | **External 5 V** | Do not power from the UNO 5 V pin |
| Servo | GND (brown) | **Common GND** | Must share GND with the UNO |
| Buzzer (active) | + | **D9** | Direct for a small buzzer; use a transistor for a loud one |
| Buzzer | − | GND | |
| Push button | Leg 1 | **D10** | Default firmware assumes 5 V + 10 kΩ pull-down |
| Push button | Leg 2 | **5 V** | |
| Pull-down resistor | 10 kΩ | D10 to GND | Required with the default `BUTTON_USE_PULLUP 0` |
| HC-05 | VCC | 5 V | 5 V on most breakout boards |
| HC-05 | GND | GND | |
| HC-05 | TXD | **D2** | HC-05 transmit → Arduino receive |
| HC-05 | RXD | **D3 via divider** | HC-05 RX is 3.3 V; use 1 kΩ series + 2 kΩ to GND |
| DS3231 RTC | VCC | 5 V | Module is 5 V tolerant on most boards |
| DS3231 RTC | GND | GND | |
| DS3231 RTC | SDA | **A4** | I2C data |
| DS3231 RTC | SCL | **A5** | I2C clock |
| DS3231 RTC | CR2032 | Battery holder | Keeps time when main power is off |

## Power

- The servo can draw several hundred mA and stall higher. Power it from a
  separate 5 V supply and connect that supply's GND to the UNO GND.
- USB alone may brown out when the servo moves. If the board resets during a
  dispense, the supply is the first thing to check.
- The DS3231 and HC-05 can share the UNO 5 V pin. The servo should not.

## Button wiring options

Default (`BUTTON_USE_PULLUP 0`): button between **5 V** and **D10**, 10 kΩ from
D10 to GND. Pressed = HIGH.

Alternative (`BUTTON_USE_PULLUP 1` in `Config.h`): button between **D10** and
**GND**, internal pull-up enabled. Pressed = LOW.

Never mix the two. A floating input causes false acknowledgements.

## Pin conflicts

- D2/D3 are used by `SoftwareSerial` for the HC-05.
- The Servo library disables PWM on D9 and D10, but `digitalWrite()` and
  `tone()` still work there. The buzzer and button are unaffected.
- D0/D1 stay free for the USB serial monitor at 115200 baud.
