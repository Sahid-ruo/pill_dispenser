#pragma once

#include <Arduino.h>

#include "Config.h"

struct Schedule {
  uint8_t id;                    // 1..MAX_SCHEDULES, stable for the slot
  uint8_t hour;                  // 0..23
  uint8_t minute;                // 0..59
  uint8_t daysMask;              // bit 0 = Sunday .. bit 6 = Saturday
  uint8_t enabled;               // 0 or 1
  char name[SCHEDULE_NAME_LEN];  // null-terminated, non-empty
};

enum EventType : uint8_t {
  EVENT_NONE = 0,
  EVENT_REMINDER = 1,
  EVENT_DISPENSED = 2,
  EVENT_ACKNOWLEDGED = 3,
  EVENT_MISSED = 4,
  EVENT_MANUAL_DISPENSE = 5,
  EVENT_TIME_SET = 6,
  EVENT_SCHEDULE_CHANGED = 7,
  EVENT_BOOT = 8
};

struct HistoryEvent {
  uint32_t epoch;
  uint16_t seq;
  uint8_t type;
  uint8_t scheduleId;
};

inline bool dayEnabled(uint8_t mask, uint8_t weekday) {
  return (mask & (1u << weekday)) != 0;
}

inline const char* eventTypeName(uint8_t type) {
  switch (type) {
    case EVENT_REMINDER: return "REMINDER";
    case EVENT_DISPENSED: return "DISPENSED";
    case EVENT_ACKNOWLEDGED: return "ACKNOWLEDGED";
    case EVENT_MISSED: return "MISSED";
    case EVENT_MANUAL_DISPENSE: return "MANUAL_DISPENSE";
    case EVENT_TIME_SET: return "TIME_SET";
    case EVENT_SCHEDULE_CHANGED: return "SCHEDULE_CHANGED";
    case EVENT_BOOT: return "BOOT";
    default: return "UNKNOWN";
  }
}
