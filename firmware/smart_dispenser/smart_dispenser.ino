// Smart Medicine Dispenser - Arduino UNO firmware
//
// Standalone schedule control runs even when Bluetooth is disconnected.
// Bluetooth is a management/status channel only; it cannot make the servo move
// unless a valid, explicitly confirmed DISPENSE command is received.

#include <SoftwareSerial.h>
#include <Wire.h>
#include <avr/wdt.h>

#include "Button.h"
#include "Buzzer.h"
#include "Config.h"
#include "Dispenser.h"
#include "Protocol.h"
#include "RtcClock.h"
#include "Scheduler.h"
#include "Storage.h"
#include "Types.h"

SoftwareSerial bt(PIN_BT_RX, PIN_BT_TX);

Storage storage;
RtcClock rtcClock;
Buzzer buzzer;
Button button;
Dispenser dispenser;
Scheduler scheduler(storage, dispenser, buzzer);
Protocol protocol(bt, storage, scheduler, dispenser, rtcClock);

static uint32_t lastHeartbeatMs = 0;

static void logEvent(uint8_t type, uint8_t scheduleId) {
  uint32_t epoch = rtcClock.isValid() ? rtcClock.now().unixtime() : 0;
  storage.addHistory(type, scheduleId, epoch);
  protocol.sendEvent(type, scheduleId);

  Serial.print(F("EVENT "));
  Serial.print(eventTypeName(type));
  Serial.print(F(" id="));
  Serial.println(scheduleId);
}

static void printBootStatus(bool rtcOk, bool storageOk) {
  Serial.println();
  Serial.println(F("=== Smart Medicine Dispenser ==="));
  Serial.print(F("Firmware: "));
  Serial.println(F(FW_VERSION));
  Serial.print(F("RTC: "));
  if (!rtcClock.isPresent()) {
    Serial.println(F("NOT FOUND (check A4/A5, power, battery)"));
  } else if (!rtcOk) {
    Serial.println(F("FOUND BUT TIME INVALID (SET_TIME required)"));
  } else {
    char time[20];
    rtcClock.formatDateTime(time, sizeof(time));
    Serial.print(F("OK "));
    Serial.println(time);
  }

  Serial.print(F("Storage: "));
  if (storageOk) {
    Serial.println(F("OK"));
  } else {
    Serial.println(F("RECOVERED (invalid EEPROM data was reset)"));
  }
  Serial.print(F("Schedules: "));
  Serial.println(storage.count());
  Serial.println(F("Bluetooth: 9600 8N1 on D2/D3"));
  Serial.println(F("Pins: servo D8, buzzer D9, button D10"));
  Serial.println(F("================================="));
}

void setup() {
  Serial.begin(115200);
  bt.begin(BT_BAUD);

  button.begin();
  buzzer.begin();
  dispenser.begin();

  bool rtcOk = rtcClock.begin();
  bool storageOk = storage.begin();

  scheduler.begin();
  protocol.begin();

  printBootStatus(rtcOk, storageOk);
  storage.addHistory(EVENT_BOOT, 0, rtcClock.isValid() ? rtcClock.now().unixtime() : 0);
  lastHeartbeatMs = millis();
  wdt_enable(WDTO_8S);
}

void loop() {
  wdt_reset();

  rtcClock.loop();
  button.loop();

  DateTime now = rtcClock.now();
  bool rtcValid = rtcClock.isValid();

  if (button.takePressed() && scheduler.isActive()) {
    uint8_t acknowledged = 0;
    uint32_t epoch = rtcValid ? now.unixtime() : 0;
    if (scheduler.acknowledge(0, epoch, acknowledged)) {
      Serial.print(F("BUTTON ACK id="));
      Serial.println(acknowledged);
    }
  }

  scheduler.loop(now, rtcValid);
  buzzer.loop();
  dispenser.loop();
  protocol.loop();

  uint8_t type = 0;
  uint8_t scheduleId = 0;
  while (scheduler.takeEvent(type, scheduleId)) {
    logEvent(type, scheduleId);
  }
  while (dispenser.takeEvent(type, scheduleId)) {
    logEvent(type, scheduleId);
  }

  if (millis() - lastHeartbeatMs >= 60000UL) {
    lastHeartbeatMs = millis();
    char time[20];
    if (rtcValid) {
      rtcClock.formatDateTime(time, sizeof(time));
    } else {
      time[0] = 0;
    }
    Serial.print(F("STATUS rtc="));
    Serial.print(rtcValid ? F("valid") : F("invalid"));
    Serial.print(F(" time="));
    Serial.print(time);
    Serial.print(F(" schedules="));
    Serial.print(storage.count());
    Serial.print(F(" reminder="));
    Serial.print(scheduler.activeId());
    Serial.print(F(" servo="));
    Serial.println(dispenser.stateName());
  }
}
