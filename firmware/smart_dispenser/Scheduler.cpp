#include "Scheduler.h"

#include "Config.h"
#include "Types.h"

Scheduler::Scheduler(Storage& storage, Dispenser& dispenser, Buzzer& buzzer)
    : _storage(storage), _dispenser(dispenser), _buzzer(buzzer) {}

void Scheduler::begin() {
  _queueCount = 0;
  _lastActiveId = 0;
  _eventHead = 0;
  _eventCount = 0;
}

void Scheduler::loop(const DateTime& now, bool rtcValid) {
  uint32_t epoch = rtcValid ? now.unixtime() : 0;

  if (rtcValid) {
    uint32_t epochMinute = epoch / 60;

    for (uint8_t i = 0; i < MAX_SCHEDULES; i++) {
      Schedule* s = _storage.slot(i);
      if (s == nullptr || s->name[0] == 0 || !s->enabled) continue;
      if (s->hour != now.hour() || s->minute != now.minute()) continue;
      if (!dayEnabled(s->daysMask, now.dayOfTheWeek())) continue;
      if (_storage.wasFired(s->id, epochMinute)) continue;
      if (isQueued(s->id)) continue;

      // Persist before buzzing/dispensing so a reset in the same minute
      // cannot trigger the same dose twice.
      _storage.markFired(s->id, epochMinute);
      enqueue(s->id);

#if AUTO_DISPENSE_ON_REMINDER
      _dispenser.requestAuto(s->id);
#endif
    }
  }

  startActive();

  if (_queueCount > 0 && (millis() - _activeStartedMs) >= REMINDER_TIMEOUT_MS) {
    uint8_t missedId = _queue[0];
    pushEvent(EVENT_MISSED, missedId);
    _buzzer.stop();
    removeAt(0);
    startActive();
  }
}

bool Scheduler::acknowledge(uint8_t requestedId, uint32_t epoch, uint8_t& acknowledgedId) {
  (void)epoch;
  if (_queueCount == 0) return false;

  uint8_t active = _queue[0];
  if (requestedId != 0 && requestedId != active) return false;

  acknowledgedId = active;
  pushEvent(EVENT_ACKNOWLEDGED, active);
  _buzzer.stop();
  removeAt(0);
  startActive();
  return true;
}

void Scheduler::cancel(uint8_t scheduleId) {
  for (uint8_t i = 0; i < _queueCount; i++) {
    if (_queue[i] != scheduleId) continue;
    bool wasActive = (i == 0);
    removeAt(i);
    if (wasActive) {
      _buzzer.stop();
      startActive();
    }
    return;
  }
}

const char* Scheduler::activeName() const {
  if (_queueCount == 0) return "";
  const Schedule* s = _storage.slot(_queue[0] - 1);
  if (s == nullptr || s->name[0] == 0) return "";
  return s->name;
}

bool Scheduler::takeEvent(uint8_t& type, uint8_t& scheduleId) {
  if (_eventCount == 0) return false;
  type = _events[_eventHead].type;
  scheduleId = _events[_eventHead].scheduleId;
  _eventHead = (_eventHead + 1) % 4;
  _eventCount--;
  return true;
}

bool Scheduler::isQueued(uint8_t scheduleId) const {
  for (uint8_t i = 0; i < _queueCount; i++) {
    if (_queue[i] == scheduleId) return true;
  }
  return false;
}

void Scheduler::enqueue(uint8_t scheduleId) {
  if (_queueCount >= MAX_SCHEDULES || isQueued(scheduleId)) return;
  _queue[_queueCount++] = scheduleId;
}

void Scheduler::removeAt(uint8_t index) {
  if (index >= _queueCount) return;
  for (uint8_t i = index; i + 1 < _queueCount; i++) {
    _queue[i] = _queue[i + 1];
  }
  _queueCount--;
  if (_queueCount == 0) _lastActiveId = 0;
}

void Scheduler::startActive() {
  if (_queueCount == 0) {
    _lastActiveId = 0;
    return;
  }

  uint8_t active = _queue[0];
  if (active == _lastActiveId) return;

  _lastActiveId = active;
  _activeStartedMs = millis();
  _buzzer.start();
  pushEvent(EVENT_REMINDER, active);
}

void Scheduler::pushEvent(uint8_t type, uint8_t scheduleId) {
  if (_eventCount >= 4) return;
  uint8_t index = (_eventHead + _eventCount) % 4;
  _events[index].type = type;
  _events[index].scheduleId = scheduleId;
  _eventCount++;
}
