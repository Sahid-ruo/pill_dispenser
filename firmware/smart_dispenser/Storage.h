#pragma once

#include <Arduino.h>

#include "Types.h"

class Storage {
 public:
  bool begin();
  bool isValid() const { return _valid; }
  bool wasRecovered() const { return _recovered; }

  uint8_t count() const { return _count; }
  Schedule* slot(uint8_t index);
  Schedule* find(uint8_t id);

  uint8_t add(const char* name, uint8_t hour, uint8_t minute, uint8_t daysMask, bool enabled);
  bool update(uint8_t id, const char* name, uint8_t hour, uint8_t minute, uint8_t daysMask, bool enabled);
  bool remove(uint8_t id);

  bool wasFired(uint8_t id, uint32_t epochMinute) const;
  void markFired(uint8_t id, uint32_t epochMinute);

  uint32_t lastManualDispense() const { return _lastManualDispense; }
  void setLastManualDispense(uint32_t epoch);

  void addHistory(uint8_t type, uint8_t scheduleId, uint32_t epoch);
  uint8_t historyCount() const { return _historyCount; }
  HistoryEvent* historyAt(uint8_t newestIndex);

 private:
  bool _valid = false;
  bool _recovered = false;
  uint8_t _count = 0;
  uint32_t _lastManualDispense = 0;
  uint8_t _historyHead = 0;
  uint8_t _historyCount = 0;
  uint16_t _historySeq = 0;

  // Scratch objects only. Persistent data lives in EEPROM to keep RAM free.
  Schedule _scratch;
  HistoryEvent _historyScratch;

  bool loadConfig();
  bool loadHistory();
  void writeConfig();
  void writeHistory();
  void resetConfig();
  void resetHistory();
  bool configBlank() const;
  bool historyBlank() const;

  bool readSchedule(uint8_t index, Schedule& out) const;
  void writeSchedule(uint8_t index, const Schedule& schedule);
  uint32_t readLastFired(uint8_t index) const;
  void writeLastFired(uint8_t index, uint32_t value);
  void readHistoryEvent(uint8_t index, HistoryEvent& out) const;
  void writeHistoryEvent(uint8_t index, const HistoryEvent& event);
  uint16_t configCrc() const;
  uint16_t historyCrc() const;
};
