#pragma once

#include <Arduino.h>
#include <RTClib.h>

class RtcClock {
 public:
  bool begin();
  void loop();

  bool isPresent() const { return _present; }
  bool isValid() const { return _valid; }
  const DateTime& now() const { return _now; }

  // Returns false only when the RTC is missing or the input is invalid.
  // changed is false when the stored time is already within 2 seconds.
  bool setDateTime(const char* iso, bool& changed);

  void formatDateTime(char* out, size_t len) const;
  void formatEpoch(uint32_t epoch, char* out, size_t len) const;

 private:
  RTC_DS3231 _rtc;
  DateTime _now;
  bool _present = false;
  bool _valid = false;
  uint32_t _lastReadMs = 0;
  uint32_t _lastCheckMs = 0;

  bool parseIso(const char* iso, DateTime& out) const;
  bool plausible(const DateTime& dt) const;
};
