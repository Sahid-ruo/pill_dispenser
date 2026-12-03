#pragma once

#include <Arduino.h>

#define FW_NAME "Smart Medicine Dispenser"
#define FW_VERSION "1.0.0"

// ---------------------------------------------------------------------------
// Pin map. Do not change without updating the wiring documentation.
// ---------------------------------------------------------------------------
#define PIN_SERVO 8
#define PIN_BUZZER 9
#define PIN_BUTTON 10
#define PIN_BT_RX 2  // Arduino RX <- HC-05 TXD
#define PIN_BT_TX 3  // Arduino TX -> divider -> HC-05 RXD

#define BT_BAUD 9600

// ---------------------------------------------------------------------------
// Hardware options. Defaults match the wiring in the project brief:
// button to 5V with a 10k pull-down, active buzzer, HC-05 at 9600.
// ---------------------------------------------------------------------------
#ifndef BUZZER_ACTIVE
#define BUZZER_ACTIVE 1  // 1 = active buzzer (digitalWrite), 0 = passive (tone)
#endif

#ifndef BUTTON_USE_PULLUP
#define BUTTON_USE_PULLUP 0  // 1 = button to GND + INPUT_PULLUP
#endif

#ifndef AUTO_DISPENSE_ON_REMINDER
#define AUTO_DISPENSE_ON_REMINDER 1  // 0 = buzz only; dispense only on command
#endif

#ifndef SERVO_DETACH_WHEN_IDLE
#define SERVO_DETACH_WHEN_IDLE 1
#endif

// ---------------------------------------------------------------------------
// Servo timing. These are starting values only. Test the mechanism and adjust
// them before putting real medicine in the dispenser.
// ---------------------------------------------------------------------------
#define SERVO_REST_ANGLE 0
#define SERVO_DISPENSE_ANGLE 90
#define SERVO_MOVE_MS 700
#define SERVO_HOLD_MS 600
#define SERVO_RETURN_MS 700
#define SERVO_SETTLE_MS 400

// ---------------------------------------------------------------------------
// Buzzer pattern.
// ---------------------------------------------------------------------------
#define BUZZER_ON_MS 180
#define BUZZER_OFF_MS 180
#define BUZZER_BEEPS 3
#define BUZZER_PAUSE_MS 4000
#define BUZZER_FREQ_HZ 2000

// ---------------------------------------------------------------------------
// Button and reminders.
// ---------------------------------------------------------------------------
#define BUTTON_DEBOUNCE_MS 50
#define REMINDER_TIMEOUT_MS 300000UL  // 5 minutes

// ---------------------------------------------------------------------------
// Limits. Keep these small: the UNO has 2 KB SRAM.
// ---------------------------------------------------------------------------
#define MAX_SCHEDULES 10
#define SCHEDULE_NAME_LEN 17
#define MAX_HISTORY 32
#define MAX_LINE_LEN 136
#define MAX_REQUEST_ID_LEN 12

// ---------------------------------------------------------------------------
// Protocol / duplicate protection.
// ---------------------------------------------------------------------------
#define LINK_ACTIVE_MS 30000UL
#define DUPLICATE_WINDOW_MS 30000UL
#define DUP_CACHE_SIZE 1
#define DISPENSE_CONFIRM_COOLDOWN_MS 10000UL

// ---------------------------------------------------------------------------
// EEPROM layout markers. Offsets live in Storage.cpp.
// ---------------------------------------------------------------------------
#define EEPROM_MAGIC 0x5044
#define EEPROM_VERSION 1
#define HISTORY_MAGIC 0x4849
