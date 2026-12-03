#include "RtcClock.h"

#include <Wire.h>
#include <stdio.h>
#include <string.h>

static bool isLeapYear(uint16_t year) {
  return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
}

static uint8_t daysInMonth(uint16_t year, uint8_t month) {
  static const uint8_t days[] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
  if (month < 1 || month > 12) return 0;
  if (month == 2 && isLeapYear(year)) return 29;
  return days[month - 1];
}

bool RtcClock::begin() {
  Wire.begin();
  _present = _rtc.begin();
  if (!_present) {
    _valid = false;
    return false;
  }

  if (_rtc.lostPower()) {
    _valid = false;
    _now = _rtc.now();
    return false;
  }

  _now = _rtc.now();
  _valid = plausible(_now);
  _lastReadMs = millis();
  _lastCheckMs = _lastReadMs;
  return _valid;
}

void RtcClock::loop() {
  uint32_t ms = millis();

  if (_present && (ms - _lastReadMs >= 250)) {
    _lastReadMs = ms;
    _now = _rtc.now();
  }

  if (!_present || (ms - _lastCheckMs < 5000)) return;
  _lastCheckMs = ms;

  if (_rtc.lostPower()) {
    _valid = false;
  } else if (!_valid && plausible(_now)) {
    _valid = true;
  }
}

bool RtcClock::setDateTime(const char* iso, bool& changed) {
  changed = false;

  DateTime requested;
  if (!parseIso(iso, requested)) return false;

  if (!_present) {
    _present = _rtc.begin();
    if (!_present) return false;
  }

  if (_valid) {
    uint32_t current = _now.unixtime();
    uint32_t target = requested.unixtime();
    uint32_t diff = current > target ? current - target : target - current;
    if (diff <= 2) {
      _now = requested;
      return true;
    }
  }

  _rtc.adjust(requested);
  _now = requested;
  _valid = true;
  _lastReadMs = millis();
  _lastCheckMs = _lastReadMs;
  changed = true;
  return true;
}

void RtcClock::formatDateTime(char* out, size_t len) const {
  if (out == nullptr || len == 0) return;
  snprintf(out, len, "%04u-%02u-%02uT%02u:%02u:%02u",
           (unsigned)_now.year(), (unsigned)_now.month(), (unsigned)_now.day(),
           (unsigned)_now.hour(), (unsigned)_now.minute(), (unsigned)_now.second());
}

void RtcClock::formatEpoch(uint32_t epoch, char* out, size_t len) const {
  if (out == nullptr || len == 0) return;
  if (epoch == 0) {
    out[0] = 0;
    return;
  }
  DateTime dt(epoch);
  snprintf(out, len, "%04u-%02u-%02uT%02u:%02u:%02u",
           (unsigned)dt.year(), (unsigned)dt.month(), (unsigned)dt.day(),
           (unsigned)dt.hour(), (unsigned)dt.minute(), (unsigned)dt.second());
}

bool RtcClock::parseIso(const char* iso, DateTime& out) const {
  if (iso == nullptr) return false;
  size_t len = strlen(iso);
  if (len != 19) return false;
  if (iso[4] != '-' || iso[7] != '-' || (iso[10] != 'T' && iso[10] != ' ') ||
      iso[13] != ':' || iso[16] != ':') {
    return false;
  }

  for (uint8_t i = 0; i < 19; i++) {
    if (i == 4 || i == 7 || i == 10 || i == 13 || i == 16) continue;
    if (iso[i] < '0' || iso[i] > '9') return false;
  }

  uint16_t year = (iso[0] - '0') * 1000 + (iso[1] - '0') * 100 +
                  (iso[2] - '0') * 10 + (iso[3] - '0');
  uint8_t month = (iso[5] - '0') * 10 + (iso[6] - '0');
  uint8_t day = (iso[8] - '0') * 10 + (iso[9] - '0');
  uint8_t hour = (iso[11] - '0') * 10 + (iso[12] - '0');
  uint8_t minute = (iso[14] - '0') * 10 + (iso[15] - '0');
  uint8_t second = (iso[17] - '0') * 10 + (iso[18] - '0');

  DateTime dt(year, month, day, hour, minute, second);
  if (!plausible(dt)) return false;
  out = dt;
  return true;
}

bool RtcClock::plausible(const DateTime& dt) const {
  if (dt.year() < 2020 || dt.year() > 2099) return false;
  if (dt.month() < 1 || dt.month() > 12) return false;
  if (dt.hour() > 23 || dt.minute() > 59 || dt.second() > 59) return false;
  uint8_t maxDay = daysInMonth(dt.year(), dt.month());
  return dt.day() >= 1 && dt.day() <= maxDay;
}
