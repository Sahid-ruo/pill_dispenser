#include "Protocol.h"

#include <stdio.h>
#include <string.h>

Protocol::Protocol(Stream& bt, Storage& storage, Scheduler& scheduler, Dispenser& dispenser,
                   RtcClock& rtc)
    : _bt(bt), _storage(storage), _scheduler(scheduler), _dispenser(dispenser), _rtc(rtc) {}

void Protocol::begin() {
  _len = 0;
  _overflow = false;
  _lastRxMs = 0;
  _lastManualMs = 0;
  memset(_cache, 0, sizeof(_cache));
}

void Protocol::loop() {
  while (_bt.available()) {
    char c = (char)_bt.read();
    _lastRxMs = millis();

    if (c == '\r') continue;

    if (c == '\n') {
      if (_overflow) {
        sendError("", "", "LINE_TOO_LONG");
        _overflow = false;
        _len = 0;
        continue;
      }
      if (_len > 0) {
        _line[_len] = 0;
        handleLine(_line);
        _len = 0;
      }
      continue;
    }

    if (_overflow) continue;
    if (_len >= MAX_LINE_LEN - 1) {
      _overflow = true;
      _len = 0;
      continue;
    }
    _line[_len++] = c;
  }
}

bool Protocol::linkActive() const {
  return _lastRxMs != 0 && (millis() - _lastRxMs) < LINK_ACTIVE_MS;
}

void Protocol::handleLine(char* line) {
  JsonDocument doc;
  DeserializationError error = deserializeJson(doc, line);
  if (error) {
    sendError("", "", error == DeserializationError::NoMemory ? "OUT_OF_MEMORY"
                                                              : "INVALID_JSON");
    return;
  }

  const char* command = doc["command"] | "";
  const char* requestId = doc["request_id"] | "";

  if (command[0] == 0) {
    sendError("", requestId, "MISSING_COMMAND");
    return;
  }
  if (strlen(requestId) > MAX_REQUEST_ID_LEN) {
    sendError(command, "", "REQUEST_ID_TOO_LONG");
    return;
  }

  if (strcmp(command, "GET_STATUS") == 0) {
    handleGetStatus(requestId);
  } else if (strcmp(command, "GET_TIME") == 0) {
    handleGetTime(requestId);
  } else if (strcmp(command, "SET_TIME") == 0) {
    handleSetTime(doc, requestId);
  } else if (strcmp(command, "ADD_MEDICINE") == 0) {
    handleAddMedicine(doc, requestId);
  } else if (strcmp(command, "UPDATE_MEDICINE") == 0) {
    handleUpdateMedicine(doc, requestId);
  } else if (strcmp(command, "DELETE_MEDICINE") == 0) {
    handleDeleteMedicine(doc, requestId);
  } else if (strcmp(command, "GET_SCHEDULES") == 0) {
    handleGetSchedules(requestId);
  } else if (strcmp(command, "ACKNOWLEDGE") == 0) {
    handleAcknowledge(doc, requestId);
  } else if (strcmp(command, "DISPENSE") == 0) {
    handleDispense(doc, requestId);
  } else if (strcmp(command, "GET_HISTORY") == 0) {
    handleGetHistory(doc, requestId);
  } else if (strcmp(command, "PING") == 0) {
    beginResponse("PING", true, requestId);
    _bt.print(F(",\"uptime_ms\":"));
    _bt.print(millis());
    _bt.print('}');
  } else {
    sendError(command, requestId, "UNKNOWN_COMMAND");
  }
}

void Protocol::handleGetStatus(const char* requestId) {
  beginResponse("GET_STATUS", true, requestId);
  _bt.print(F(",\"fw\":\"" FW_VERSION "\""));
  _bt.print(F(",\"rtc_present\":"));
  printBool(_rtc.isPresent());
  _bt.print(F(",\"rtc_valid\":"));
  printBool(_rtc.isValid());
  _bt.print(F(",\"time\":\""));
  if (_rtc.isValid()) {
    char time[20];
    _rtc.formatDateTime(time, sizeof(time));
    _bt.print(time);
  }
  _bt.print('"');
  _bt.print(F(",\"reminder_active\":"));
  printBool(_scheduler.isActive());
  _bt.print(F(",\"reminder_id\":"));
  _bt.print(_scheduler.activeId());
  _bt.print(F(",\"reminder_name\":\""));
  printString(_scheduler.activeName());
  _bt.print('"');
  _bt.print(F(",\"schedules\":"));
  _bt.print(_storage.count());
  _bt.print(F(",\"servo\":\""));
  _bt.print(_dispenser.stateName());
  _bt.print('"');
  _bt.print(F(",\"storage_ok\":"));
  printBool(_storage.isValid());
  _bt.print(F(",\"storage_recovered\":"));
  printBool(_storage.wasRecovered());
  _bt.print(F(",\"link\":\""));
  _bt.print(linkActive() ? F("active") : F("idle"));
  _bt.print('"');
  _bt.print('}');
}

void Protocol::handleGetTime(const char* requestId) {
  beginResponse("GET_TIME", true, requestId);
  _bt.print(F(",\"rtc_valid\":"));
  printBool(_rtc.isValid());
  _bt.print(F(",\"time\":\""));
  if (_rtc.isValid()) {
    char time[20];
    _rtc.formatDateTime(time, sizeof(time));
    _bt.print(time);
  }
  _bt.print(F("\"}"));
}

void Protocol::handleSetTime(JsonDocument& doc, const char* requestId) {
  const char* datetime = doc["datetime"] | "";
  bool changed = false;
  if (!_rtc.setDateTime(datetime, changed)) {
    sendError("SET_TIME", requestId, "RTC_UNAVAILABLE_OR_INVALID_TIME");
    return;
  }

  if (changed) {
    _storage.addHistory(EVENT_TIME_SET, 0, _rtc.now().unixtime());
  }

  beginResponse("SET_TIME", true, requestId);
  _bt.print(F(",\"updated\":"));
  printBool(changed);
  _bt.print(F(",\"time\":\""));
  char time[20];
  _rtc.formatDateTime(time, sizeof(time));
  _bt.print(time);
  _bt.print(F("\"}"));
}

void Protocol::handleAddMedicine(JsonDocument& doc, const char* requestId) {
  if (isDuplicateRequest(requestId)) {
    sendError("ADD_MEDICINE", requestId, "DUPLICATE_REQUEST");
    return;
  }

  const char* name = doc["name"] | "";
  int hour = doc["hour"] | -1;
  int minute = doc["minute"] | -1;
  int days = doc["days_mask"] | 0;
  bool enabled = doc["enabled"] | true;
  uint8_t daysMask = 0;

  if (!validName(name)) {
    sendError("ADD_MEDICINE", requestId, "INVALID_NAME");
    return;
  }
  if (days < 1 || days > 0x7F) {
    sendError("ADD_MEDICINE", requestId, "INVALID_DAYS");
    return;
  }
  daysMask = (uint8_t)days;
  if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
    sendError("ADD_MEDICINE", requestId, "INVALID_TIME");
    return;
  }
  if (duplicateSchedule(name, (uint8_t)hour, (uint8_t)minute, daysMask, 0)) {
    sendError("ADD_MEDICINE", requestId, "DUPLICATE_SCHEDULE");
    return;
  }

  uint8_t id = _storage.add(name, (uint8_t)hour, (uint8_t)minute, daysMask, enabled);
  if (id == 0) {
    sendError("ADD_MEDICINE", requestId, "SCHEDULE_LIMIT");
    return;
  }

  _storage.addHistory(EVENT_SCHEDULE_CHANGED, id, nowEpoch());
  rememberRequest(requestId);

  beginResponse("ADD_MEDICINE", true, requestId);
  _bt.print(F(",\"id\":"));
  _bt.print(id);
  _bt.print('}');
}

void Protocol::handleUpdateMedicine(JsonDocument& doc, const char* requestId) {
  if (isDuplicateRequest(requestId)) {
    sendError("UPDATE_MEDICINE", requestId, "DUPLICATE_REQUEST");
    return;
  }

  int id = doc["id"] | 0;
  const char* name = doc["name"] | "";
  int hour = doc["hour"] | -1;
  int minute = doc["minute"] | -1;
  int days = doc["days_mask"] | 0;
  bool enabled = doc["enabled"] | true;
  uint8_t daysMask = 0;

  if (id < 1 || id > MAX_SCHEDULES || _storage.find((uint8_t)id) == nullptr) {
    sendError("UPDATE_MEDICINE", requestId, "SCHEDULE_NOT_FOUND");
    return;
  }
  if (!validName(name)) {
    sendError("UPDATE_MEDICINE", requestId, "INVALID_NAME");
    return;
  }
  if (days < 1 || days > 0x7F) {
    sendError("UPDATE_MEDICINE", requestId, "INVALID_DAYS");
    return;
  }
  daysMask = (uint8_t)days;
  if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
    sendError("UPDATE_MEDICINE", requestId, "INVALID_TIME");
    return;
  }
  if (duplicateSchedule(name, (uint8_t)hour, (uint8_t)minute, daysMask, (uint8_t)id)) {
    sendError("UPDATE_MEDICINE", requestId, "DUPLICATE_SCHEDULE");
    return;
  }

  if (!_storage.update((uint8_t)id, name, (uint8_t)hour, (uint8_t)minute, daysMask, enabled)) {
    sendError("UPDATE_MEDICINE", requestId, "SCHEDULE_NOT_FOUND");
    return;
  }

  if (!enabled) {
    _scheduler.cancel((uint8_t)id);
    _dispenser.cancelAuto((uint8_t)id);
  }

  _storage.addHistory(EVENT_SCHEDULE_CHANGED, (uint8_t)id, nowEpoch());
  rememberRequest(requestId);

  beginResponse("UPDATE_MEDICINE", true, requestId);
  _bt.print(F(",\"id\":"));
  _bt.print(id);
  _bt.print('}');
}

void Protocol::handleDeleteMedicine(JsonDocument& doc, const char* requestId) {
  if (isDuplicateRequest(requestId)) {
    sendError("DELETE_MEDICINE", requestId, "DUPLICATE_REQUEST");
    return;
  }

  int id = doc["id"] | 0;
  if (id < 1 || id > MAX_SCHEDULES || !_storage.remove((uint8_t)id)) {
    sendError("DELETE_MEDICINE", requestId, "SCHEDULE_NOT_FOUND");
    return;
  }

  _scheduler.cancel((uint8_t)id);
  _dispenser.cancelAuto((uint8_t)id);
  _storage.addHistory(EVENT_SCHEDULE_CHANGED, (uint8_t)id, nowEpoch());
  rememberRequest(requestId);

  beginResponse("DELETE_MEDICINE", true, requestId);
  _bt.print(F(",\"id\":"));
  _bt.print(id);
  _bt.print('}');
}

void Protocol::handleGetSchedules(const char* requestId) {
  beginResponse("GET_SCHEDULES", true, requestId);
  _bt.print(F(",\"schedules\":["));

  bool first = true;
  for (uint8_t i = 0; i < MAX_SCHEDULES; i++) {
    const Schedule* s = _storage.slot(i);
    if (s == nullptr || s->name[0] == 0) continue;
    if (!first) _bt.print(',');
    printSchedule(*s);
    first = false;
  }

  _bt.print(F("]}"));
}

void Protocol::handleAcknowledge(JsonDocument& doc, const char* requestId) {
  int requestedId = doc["id"] | 0;
  if (requestedId < 0 || requestedId > 255) {
    sendError("ACKNOWLEDGE", requestId, "INVALID_ID");
    return;
  }

  uint8_t acknowledged = 0;
  if (!_scheduler.acknowledge((uint8_t)requestedId, nowEpoch(), acknowledged)) {
    sendError("ACKNOWLEDGE", requestId, "NO_ACTIVE_REMINDER");
    return;
  }

  beginResponse("ACKNOWLEDGE", true, requestId);
  _bt.print(F(",\"acknowledged\":true,\"id\":"));
  _bt.print(acknowledged);
  _bt.print('}');
}

void Protocol::handleDispense(JsonDocument& doc, const char* requestId) {
  bool confirm = doc["confirm"] | false;
  if (!confirm) {
    sendError("DISPENSE", requestId, "CONFIRMATION_REQUIRED");
    return;
  }

  if (isDuplicateRequest(requestId)) {
    beginResponse("DISPENSE", true, requestId);
    _bt.print(F(",\"duplicate\":true,\"dispensed\":false}"));
    return;
  }

  uint32_t now = nowEpoch();
  uint32_t last = _storage.lastManualDispense();
  if (now != 0 && last != 0) {
    uint32_t diff = now > last ? now - last : last - now;
    if (diff < (DISPENSE_CONFIRM_COOLDOWN_MS / 1000UL)) {
      sendError("DISPENSE", requestId, "DISPENSE_COOLDOWN");
      return;
    }
  }
  // Also rate-limit in RAM so a missing RTC cannot allow rapid repeats.
  if (_lastManualMs != 0 && (millis() - _lastManualMs) < DISPENSE_CONFIRM_COOLDOWN_MS) {
    sendError("DISPENSE", requestId, "DISPENSE_COOLDOWN");
    return;
  }

  if (_dispenser.isBusy() || !_dispenser.requestManual()) {
    sendError("DISPENSE", requestId, "BUSY");
    return;
  }

  _lastManualMs = millis();
  _storage.setLastManualDispense(now);
  rememberRequest(requestId);

  beginResponse("DISPENSE", true, requestId);
  _bt.print(F(",\"accepted\":true}"));
}

void Protocol::handleGetHistory(JsonDocument& doc, const char* requestId) {
  int limit = doc["limit"] | 10;
  if (limit < 1) limit = 10;
  if (limit > MAX_HISTORY) limit = MAX_HISTORY;
  if (limit > _storage.historyCount()) limit = _storage.historyCount();

  beginResponse("GET_HISTORY", true, requestId);
  _bt.print(F(",\"events\":["));

  for (int i = 0; i < limit; i++) {
    const HistoryEvent* event = _storage.historyAt((uint8_t)i);
    if (event == nullptr) break;
    if (i > 0) _bt.print(',');

    char time[20];
    _rtc.formatEpoch(event->epoch, time, sizeof(time));

    _bt.print(F("{\"seq\":"));
    _bt.print(event->seq);
    _bt.print(F(",\"time\":\""));
    _bt.print(time);
    _bt.print(F("\",\"type\":\""));
    _bt.print(eventTypeName(event->type));
    _bt.print(F("\",\"schedule_id\":"));
    _bt.print(event->scheduleId);
    _bt.print('}');
  }

  _bt.print(F("]}"));
}

void Protocol::sendEvent(uint8_t type, uint8_t scheduleId) {
  _bt.print(F("{\"event\":\""));
  _bt.print(eventTypeName(type));
  _bt.print(F("\",\"schedule_id\":"));
  _bt.print(scheduleId);
  _bt.print(F(",\"time\":\""));
  if (_rtc.isValid()) {
    char time[20];
    _rtc.formatDateTime(time, sizeof(time));
    _bt.print(time);
  }
  _bt.print('"');

  const HistoryEvent* latest = _storage.historyAt(0);
  if (latest != nullptr) {
    _bt.print(F(",\"seq\":"));
    _bt.print(latest->seq);
  }
  _bt.print('}');
}

void Protocol::beginResponse(const char* command, bool ok, const char* requestId) {
  _bt.print(F("{\"ok\":"));
  printBool(ok);
  _bt.print(F(",\"command\":\""));
  printString(command);
  _bt.print('"');
  printRequestId(requestId);
}

void Protocol::sendError(const char* command, const char* requestId, const char* error) {
  beginResponse(command, false, requestId);
  _bt.print(F(",\"error\":\""));
  printString(error);
  _bt.print(F("\"}"));
}

void Protocol::printRequestId(const char* requestId) {
  if (requestId == nullptr || requestId[0] == 0) return;
  _bt.print(F(",\"request_id\":\""));
  printString(requestId);
  _bt.print('"');
}

void Protocol::printString(const char* value) {
  if (value == nullptr) return;
  for (const char* p = value; *p; p++) {
    unsigned char c = (unsigned char)*p;
    switch (c) {
      case '"': _bt.print(F("\\\"")); break;
      case '\\': _bt.print(F("\\\\")); break;
      case '\n': _bt.print(F("\\n")); break;
      case '\r': _bt.print(F("\\r")); break;
      case '\t': _bt.print(F("\\t")); break;
      default:
        if (c < 0x20) {
          char escaped[7];
          snprintf(escaped, sizeof(escaped), "\\u%04x", c);
          _bt.print(escaped);
        } else {
          _bt.write(c);
        }
        break;
    }
  }
}

void Protocol::printBool(bool value) {
  _bt.print(value ? F("true") : F("false"));
}

void Protocol::printSchedule(const Schedule& schedule) {
  _bt.print(F("{\"id\":"));
  _bt.print(schedule.id);
  _bt.print(F(",\"name\":\""));
  printString(schedule.name);
  _bt.print(F("\",\"hour\":"));
  _bt.print(schedule.hour);
  _bt.print(F(",\"minute\":"));
  _bt.print(schedule.minute);
  _bt.print(F(",\"days_mask\":"));
  _bt.print(schedule.daysMask);
  _bt.print(F(",\"enabled\":"));
  printBool(schedule.enabled != 0);
  _bt.print('}');
}

bool Protocol::validName(const char* name) const {
  if (name == nullptr) return false;
  size_t len = strlen(name);
  if (len == 0 || len >= SCHEDULE_NAME_LEN) return false;
  for (size_t i = 0; i < len; i++) {
    if ((unsigned char)name[i] < 0x20) return false;
  }
  return true;
}

bool Protocol::duplicateSchedule(const char* name, uint8_t hour, uint8_t minute,
                                 uint8_t daysMask, uint8_t excludeId) const {
  for (uint8_t i = 0; i < MAX_SCHEDULES; i++) {
    const Schedule* s = _storage.slot(i);
    if (s == nullptr || s->name[0] == 0) continue;
    if (excludeId != 0 && s->id == excludeId) continue;
    if (s->hour != hour || s->minute != minute || s->daysMask != daysMask) continue;
    if (strcmp(s->name, name) == 0) return true;
  }
  return false;
}

bool Protocol::isDuplicateRequest(const char* requestId) const {
  if (requestId == nullptr || requestId[0] == 0) return false;
  for (uint8_t i = 0; i < DUP_CACHE_SIZE; i++) {
    if (_cache[i].id[0] == 0) continue;
    if (strcmp(_cache[i].id, requestId) != 0) continue;
    if ((millis() - _cache[i].ms) < DUPLICATE_WINDOW_MS) return true;
  }
  return false;
}

void Protocol::rememberRequest(const char* requestId) {
  if (requestId == nullptr || requestId[0] == 0) return;
  strncpy(_cache[_cacheNext].id, requestId, MAX_REQUEST_ID_LEN);
  _cache[_cacheNext].id[MAX_REQUEST_ID_LEN] = 0;
  _cache[_cacheNext].ms = millis();
  _cacheNext = (_cacheNext + 1) % DUP_CACHE_SIZE;
}

uint32_t Protocol::nowEpoch() const {
  return _rtc.isValid() ? _rtc.now().unixtime() : 0;
}
