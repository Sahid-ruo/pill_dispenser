#pragma once

#include <Arduino.h>
#include <RTClib.h>

#include "Buzzer.h"
#include "Dispenser.h"
#include "Storage.h"

class Scheduler {
 public:
  Scheduler(Storage& storage, Dispenser& dispenser, Buzzer& buzzer);

  void begin();
  void loop(const DateTime& now, bool rtcValid);

  bool acknowledge(uint8_t requestedId, uint32_t epoch, uint8_t& acknowledgedId);
  void cancel(uint8_t scheduleId);

  bool isActive() const { return _queueCount > 0; }
  uint8_t activeId() const { return _queueCount > 0 ? _queue[0] : 0; }
  const char* activeName() const;

  bool takeEvent(uint8_t& type, uint8_t& scheduleId);

 private:
  struct PendingEvent {
    uint8_t type;
    uint8_t scheduleId;
  };

  Storage& _storage;
  Dispenser& _dispenser;
  Buzzer& _buzzer;

  uint8_t _queue[MAX_SCHEDULES];
  uint8_t _queueCount = 0;
  uint8_t _lastActiveId = 0;
  uint32_t _activeStartedMs = 0;

  PendingEvent _events[4];
  uint8_t _eventHead = 0;
  uint8_t _eventCount = 0;

  bool isQueued(uint8_t scheduleId) const;
  void enqueue(uint8_t scheduleId);
  void removeAt(uint8_t index);
  void startActive();
  void pushEvent(uint8_t type, uint8_t scheduleId);
};
