#pragma once

#include <Arduino.h>

// Keep the JSON pool small on the UNO. ArduinoJson grows the pool on demand.
#define ARDUINOJSON_INITIAL_POOL_COUNT 1
#define ARDUINOJSON_DEFAULT_NESTING_LIMIT 4

#include <ArduinoJson.h>

#include "Config.h"
#include "Dispenser.h"
#include "RtcClock.h"
#include "Scheduler.h"
#include "Storage.h"

class Protocol {
 public:
  Protocol(Stream& bt, Storage& storage, Scheduler& scheduler, Dispenser& dispenser,
           RtcClock& rtc);

  void begin();
  void loop();
  void sendEvent(uint8_t type, uint8_t scheduleId);
  bool linkActive() const;

 private:
  Stream& _bt;
  Storage& _storage;
  Scheduler& _scheduler;
  Dispenser& _dispenser;
  RtcClock& _rtc;

  char _line[MAX_LINE_LEN];
  uint8_t _len = 0;
  bool _overflow = false;
  uint32_t _lastRxMs = 0;

  struct CachedRequest {
    char id[MAX_REQUEST_ID_LEN + 1];
    uint32_t ms;
  };
  CachedRequest _cache[DUP_CACHE_SIZE];
  uint8_t _cacheNext = 0;
  uint32_t _lastManualMs = 0;

  void handleLine(char* line);
  void handleGetStatus(const char* requestId);
  void handleGetTime(const char* requestId);
  void handleSetTime(JsonDocument& doc, const char* requestId);
  void handleAddMedicine(JsonDocument& doc, const char* requestId);
  void handleUpdateMedicine(JsonDocument& doc, const char* requestId);
  void handleDeleteMedicine(JsonDocument& doc, const char* requestId);
  void handleGetSchedules(const char* requestId);
  void handleAcknowledge(JsonDocument& doc, const char* requestId);
  void handleDispense(JsonDocument& doc, const char* requestId);
  void handleGetHistory(JsonDocument& doc, const char* requestId);

  void beginResponse(const char* command, bool ok, const char* requestId);
  void sendError(const char* command, const char* requestId, const char* error);
  void printRequestId(const char* requestId);
  void printString(const char* value);
  void printBool(bool value);
  void printSchedule(const Schedule& schedule);
  bool validName(const char* name) const;
  bool duplicateSchedule(const char* name, uint8_t hour, uint8_t minute, uint8_t daysMask,
                         uint8_t excludeId) const;
  bool isDuplicateRequest(const char* requestId) const;
  void rememberRequest(const char* requestId);
  uint32_t nowEpoch() const;
};
