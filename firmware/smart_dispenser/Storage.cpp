#include "Storage.h"

#include <EEPROM.h>
#include <string.h>

// EEPROM layout. Offsets use the actual struct sizes so padding changes cannot
// silently overlap the next region.
static const uint16_t OFF_MAGIC = 0;
static const uint16_t OFF_VERSION = OFF_MAGIC + sizeof(uint16_t);
static const uint16_t OFF_COUNT = OFF_VERSION + sizeof(uint8_t);
static const uint16_t OFF_SCHEDULES = OFF_COUNT + sizeof(uint8_t);
static const uint16_t OFF_LAST_FIRED = OFF_SCHEDULES + sizeof(Schedule) * MAX_SCHEDULES;
static const uint16_t OFF_LAST_MANUAL = OFF_LAST_FIRED + sizeof(uint32_t) * MAX_SCHEDULES;
static const uint16_t OFF_CONFIG_CRC = OFF_LAST_MANUAL + sizeof(uint32_t);
static const uint16_t OFF_CONFIG_END = OFF_CONFIG_CRC + sizeof(uint16_t);

static const uint16_t OFF_HISTORY_MAGIC = OFF_CONFIG_END;
static const uint16_t OFF_HISTORY_HEAD = OFF_HISTORY_MAGIC + sizeof(uint16_t);
static const uint16_t OFF_HISTORY_COUNT = OFF_HISTORY_HEAD + sizeof(uint8_t);
static const uint16_t OFF_HISTORY_SEQ = OFF_HISTORY_COUNT + sizeof(uint8_t);
static const uint16_t OFF_HISTORY_EVENTS = OFF_HISTORY_SEQ + sizeof(uint16_t);
static const uint16_t OFF_HISTORY_CRC =
    OFF_HISTORY_EVENTS + sizeof(HistoryEvent) * MAX_HISTORY;
static const uint16_t OFF_HISTORY_END = OFF_HISTORY_CRC + sizeof(uint16_t);

static_assert(OFF_HISTORY_END <= 1024, "EEPROM layout exceeds Arduino UNO EEPROM");

static uint16_t crc16Update(uint16_t crc, const uint8_t* data, uint16_t len) {
  for (uint16_t i = 0; i < len; i++) {
    crc ^= (uint16_t)data[i] << 8;
    for (uint8_t bit = 0; bit < 8; bit++) {
      if (crc & 0x8000) {
        crc = (crc << 1) ^ 0x1021;
      } else {
        crc <<= 1;
      }
    }
  }
  return crc;
}

static uint16_t crc16Eeprom(uint16_t crc, uint16_t address, uint16_t len) {
  for (uint16_t i = 0; i < len; i++) {
    uint8_t value = EEPROM.read(address + i);
    crc = crc16Update(crc, &value, 1);
  }
  return crc;
}

static void eepromRead(uint16_t address, void* data, uint16_t len) {
  uint8_t* out = (uint8_t*)data;
  for (uint16_t i = 0; i < len; i++) {
    out[i] = EEPROM.read(address + i);
  }
}

static void eepromWrite(uint16_t address, const void* data, uint16_t len) {
  const uint8_t* in = (const uint8_t*)data;
  for (uint16_t i = 0; i < len; i++) {
    EEPROM.update(address + i, in[i]);
  }
}

static void eepromZero(uint16_t address, uint16_t len) {
  for (uint16_t i = 0; i < len; i++) {
    EEPROM.update(address + i, 0);
  }
}

bool Storage::begin() {
  bool configOk = loadConfig();
  bool historyOk = loadHistory();
  bool blank = configBlank() && historyBlank();

  if (!configOk) resetConfig();
  if (!historyOk) resetHistory();

  _valid = true;
  _recovered = !blank && (!configOk || !historyOk);
  return !_recovered;
}

bool Storage::configBlank() const {
  for (uint16_t i = 0; i < 4; i++) {
    if (EEPROM.read(i) != 0xFF) return false;
  }
  return true;
}

bool Storage::historyBlank() const {
  return EEPROM.read(OFF_HISTORY_MAGIC) == 0xFF &&
         EEPROM.read(OFF_HISTORY_MAGIC + 1) == 0xFF;
}

bool Storage::loadConfig() {
  uint16_t magic = 0;
  eepromRead(OFF_MAGIC, &magic, sizeof(magic));
  if (magic != EEPROM_MAGIC) return false;

  uint8_t version = 0;
  eepromRead(OFF_VERSION, &version, sizeof(version));
  if (version != EEPROM_VERSION) return false;

  uint8_t storedCount = 0;
  eepromRead(OFF_COUNT, &storedCount, sizeof(storedCount));
  if (storedCount > MAX_SCHEDULES) return false;

  _count = storedCount;
  uint16_t storedCrc = 0;
  eepromRead(OFF_CONFIG_CRC, &storedCrc, sizeof(storedCrc));
  if (configCrc() != storedCrc) {
    _count = 0;
    return false;
  }

  eepromRead(OFF_LAST_MANUAL, &_lastManualDispense, sizeof(_lastManualDispense));

  uint8_t actualCount = 0;
  for (uint8_t i = 0; i < MAX_SCHEDULES; i++) {
    Schedule s;
    readSchedule(i, s);
    if (s.name[0] == 0) continue;
    if (s.id != (uint8_t)(i + 1)) return false;
    if (s.hour > 23 || s.minute > 59) return false;
    if (s.daysMask == 0 || s.daysMask > 0x7F) return false;
    if (s.enabled > 1) return false;
    if (memchr(s.name, 0, sizeof(s.name)) == nullptr) return false;
    actualCount++;
  }

  if (actualCount != storedCount) return false;
  _count = actualCount;
  return true;
}

bool Storage::loadHistory() {
  uint16_t magic = 0;
  eepromRead(OFF_HISTORY_MAGIC, &magic, sizeof(magic));
  if (magic != HISTORY_MAGIC) return false;

  eepromRead(OFF_HISTORY_HEAD, &_historyHead, sizeof(_historyHead));
  eepromRead(OFF_HISTORY_COUNT, &_historyCount, sizeof(_historyCount));
  eepromRead(OFF_HISTORY_SEQ, &_historySeq, sizeof(_historySeq));
  if (_historyHead >= MAX_HISTORY || _historyCount > MAX_HISTORY) return false;

  uint16_t storedCrc = 0;
  eepromRead(OFF_HISTORY_CRC, &storedCrc, sizeof(storedCrc));
  return historyCrc() == storedCrc;
}

uint16_t Storage::configCrc() const {
  uint16_t magic = EEPROM_MAGIC;
  uint8_t version = EEPROM_VERSION;
  uint8_t count = _count;

  uint16_t crc = 0xFFFF;
  crc = crc16Update(crc, (const uint8_t*)&magic, sizeof(magic));
  crc = crc16Update(crc, (const uint8_t*)&version, sizeof(version));
  crc = crc16Update(crc, (const uint8_t*)&count, sizeof(count));
  crc = crc16Eeprom(crc, OFF_SCHEDULES, sizeof(Schedule) * MAX_SCHEDULES);
  crc = crc16Eeprom(crc, OFF_LAST_FIRED, sizeof(uint32_t) * MAX_SCHEDULES);
  crc = crc16Eeprom(crc, OFF_LAST_MANUAL, sizeof(uint32_t));
  return crc;
}

uint16_t Storage::historyCrc() const {
  uint16_t magic = HISTORY_MAGIC;
  uint16_t crc = 0xFFFF;
  crc = crc16Update(crc, (const uint8_t*)&magic, sizeof(magic));
  crc = crc16Update(crc, (const uint8_t*)&_historyHead, sizeof(_historyHead));
  crc = crc16Update(crc, (const uint8_t*)&_historyCount, sizeof(_historyCount));
  crc = crc16Update(crc, (const uint8_t*)&_historySeq, sizeof(_historySeq));
  crc = crc16Eeprom(crc, OFF_HISTORY_EVENTS, sizeof(HistoryEvent) * MAX_HISTORY);
  return crc;
}

void Storage::writeConfig() {
  uint16_t magic = EEPROM_MAGIC;
  uint8_t version = EEPROM_VERSION;
  uint8_t count = _count;

  eepromWrite(OFF_MAGIC, &magic, sizeof(magic));
  eepromWrite(OFF_VERSION, &version, sizeof(version));
  eepromWrite(OFF_COUNT, &count, sizeof(count));
  uint16_t crc = configCrc();
  eepromWrite(OFF_CONFIG_CRC, &crc, sizeof(crc));
}

void Storage::writeHistory() {
  uint16_t magic = HISTORY_MAGIC;
  eepromWrite(OFF_HISTORY_MAGIC, &magic, sizeof(magic));
  eepromWrite(OFF_HISTORY_HEAD, &_historyHead, sizeof(_historyHead));
  eepromWrite(OFF_HISTORY_COUNT, &_historyCount, sizeof(_historyCount));
  eepromWrite(OFF_HISTORY_SEQ, &_historySeq, sizeof(_historySeq));
  uint16_t crc = historyCrc();
  eepromWrite(OFF_HISTORY_CRC, &crc, sizeof(crc));
}

void Storage::resetConfig() {
  eepromZero(OFF_SCHEDULES, sizeof(Schedule) * MAX_SCHEDULES);
  eepromZero(OFF_LAST_FIRED, sizeof(uint32_t) * MAX_SCHEDULES);
  uint32_t zero = 0;
  eepromWrite(OFF_LAST_MANUAL, &zero, sizeof(zero));
  _count = 0;
  _lastManualDispense = 0;
  writeConfig();
}

void Storage::resetHistory() {
  _historyHead = 0;
  _historyCount = 0;
  _historySeq = 0;
  eepromZero(OFF_HISTORY_EVENTS, sizeof(HistoryEvent) * MAX_HISTORY);
  writeHistory();
}

bool Storage::readSchedule(uint8_t index, Schedule& out) const {
  if (index >= MAX_SCHEDULES) return false;
  eepromRead(OFF_SCHEDULES + index * sizeof(Schedule), &out, sizeof(out));
  return true;
}

void Storage::writeSchedule(uint8_t index, const Schedule& schedule) {
  if (index >= MAX_SCHEDULES) return;
  eepromWrite(OFF_SCHEDULES + index * sizeof(Schedule), &schedule, sizeof(schedule));
}

uint32_t Storage::readLastFired(uint8_t index) const {
  uint32_t value = 0;
  if (index >= MAX_SCHEDULES) return 0;
  eepromRead(OFF_LAST_FIRED + index * sizeof(uint32_t), &value, sizeof(value));
  return value;
}

void Storage::writeLastFired(uint8_t index, uint32_t value) {
  if (index >= MAX_SCHEDULES) return;
  eepromWrite(OFF_LAST_FIRED + index * sizeof(uint32_t), &value, sizeof(value));
}

void Storage::readHistoryEvent(uint8_t index, HistoryEvent& out) const {
  if (index >= MAX_HISTORY) return;
  eepromRead(OFF_HISTORY_EVENTS + index * sizeof(HistoryEvent), &out, sizeof(out));
}

void Storage::writeHistoryEvent(uint8_t index, const HistoryEvent& event) {
  if (index >= MAX_HISTORY) return;
  eepromWrite(OFF_HISTORY_EVENTS + index * sizeof(HistoryEvent), &event, sizeof(event));
}

Schedule* Storage::slot(uint8_t index) {
  if (!readSchedule(index, _scratch)) return nullptr;
  return &_scratch;
}

Schedule* Storage::find(uint8_t id) {
  if (id < 1 || id > MAX_SCHEDULES) return nullptr;
  if (!readSchedule(id - 1, _scratch)) return nullptr;
  if (_scratch.name[0] == 0) return nullptr;
  return &_scratch;
}

uint8_t Storage::add(const char* name, uint8_t hour, uint8_t minute, uint8_t daysMask, bool enabled) {
  if (name == nullptr || name[0] == 0) return 0;
  if (strlen(name) >= SCHEDULE_NAME_LEN) return 0;
  if (hour > 23 || minute > 59) return 0;
  if (daysMask == 0 || daysMask > 0x7F) return 0;
  if (_count >= MAX_SCHEDULES) return 0;

  for (uint8_t i = 0; i < MAX_SCHEDULES; i++) {
    Schedule s;
    readSchedule(i, s);
    if (s.name[0] != 0) continue;

    memset(&s, 0, sizeof(s));
    s.id = i + 1;
    s.hour = hour;
    s.minute = minute;
    s.daysMask = daysMask;
    s.enabled = enabled ? 1 : 0;
    strncpy(s.name, name, SCHEDULE_NAME_LEN - 1);
    s.name[SCHEDULE_NAME_LEN - 1] = 0;

    writeSchedule(i, s);
    writeLastFired(i, 0);
    _count++;
    writeConfig();
    return s.id;
  }

  return 0;
}

bool Storage::update(uint8_t id, const char* name, uint8_t hour, uint8_t minute, uint8_t daysMask, bool enabled) {
  if (id < 1 || id > MAX_SCHEDULES) return false;
  if (name == nullptr || name[0] == 0) return false;
  if (strlen(name) >= SCHEDULE_NAME_LEN) return false;
  if (hour > 23 || minute > 59) return false;
  if (daysMask == 0 || daysMask > 0x7F) return false;

  Schedule s;
  readSchedule(id - 1, s);
  if (s.name[0] == 0) return false;

  bool timeChanged = (s.hour != hour) || (s.minute != minute) || (s.daysMask != daysMask);
  s.hour = hour;
  s.minute = minute;
  s.daysMask = daysMask;
  s.enabled = enabled ? 1 : 0;
  memset(s.name, 0, sizeof(s.name));
  strncpy(s.name, name, SCHEDULE_NAME_LEN - 1);
  s.name[SCHEDULE_NAME_LEN - 1] = 0;

  writeSchedule(id - 1, s);
  if (timeChanged) writeLastFired(id - 1, 0);
  writeConfig();
  return true;
}

bool Storage::remove(uint8_t id) {
  if (id < 1 || id > MAX_SCHEDULES) return false;

  Schedule s;
  readSchedule(id - 1, s);
  if (s.name[0] == 0) return false;

  memset(&s, 0, sizeof(s));
  writeSchedule(id - 1, s);
  writeLastFired(id - 1, 0);
  if (_count > 0) _count--;
  writeConfig();
  return true;
}

bool Storage::wasFired(uint8_t id, uint32_t epochMinute) const {
  if (id < 1 || id > MAX_SCHEDULES) return false;
  return readLastFired(id - 1) == epochMinute;
}

void Storage::markFired(uint8_t id, uint32_t epochMinute) {
  if (id < 1 || id > MAX_SCHEDULES) return;
  writeLastFired(id - 1, epochMinute);
  writeConfig();
}

void Storage::setLastManualDispense(uint32_t epoch) {
  _lastManualDispense = epoch;
  eepromWrite(OFF_LAST_MANUAL, &_lastManualDispense, sizeof(_lastManualDispense));
  writeConfig();
}

void Storage::addHistory(uint8_t type, uint8_t scheduleId, uint32_t epoch) {
  HistoryEvent event;
  memset(&event, 0, sizeof(event));
  event.epoch = epoch;
  event.seq = ++_historySeq;
  event.type = type;
  event.scheduleId = scheduleId;

  uint8_t index;
  if (_historyCount < MAX_HISTORY) {
    index = (_historyHead + _historyCount) % MAX_HISTORY;
    _historyCount++;
  } else {
    index = _historyHead;
    _historyHead = (_historyHead + 1) % MAX_HISTORY;
  }

  writeHistoryEvent(index, event);
  writeHistory();
}

HistoryEvent* Storage::historyAt(uint8_t newestIndex) {
  if (newestIndex >= _historyCount) return nullptr;
  uint8_t index = (_historyHead + _historyCount - 1 - newestIndex) % MAX_HISTORY;
  readHistoryEvent(index, _historyScratch);
  return &_historyScratch;
}
