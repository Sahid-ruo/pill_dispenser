#include "Dispenser.h"

#include "Config.h"
#include "Types.h"

void Dispenser::begin() {
  if (!_servo.attached()) _servo.attach(PIN_SERVO);
  _servo.write(SERVO_REST_ANGLE);
  delay(SERVO_SETTLE_MS);
#if SERVO_DETACH_WHEN_IDLE
  _servo.detach();
#endif
  _state = IDLE;
}

void Dispenser::loop() {
  uint32_t ms = millis();

  switch (_state) {
    case IDLE:
      if (_manualPending) {
        _manualPending = false;
        start(0, true);
      } else if (_pendingAutoMask != 0) {
        for (uint8_t id = 1; id <= MAX_SCHEDULES; id++) {
          uint16_t bit = (uint16_t)1 << id;
          if ((_pendingAutoMask & bit) == 0) continue;
          _pendingAutoMask &= ~bit;
          start(id, false);
          break;
        }
      }
      break;

    case TO_DISPENSE:
      if (ms - _stateStart >= SERVO_MOVE_MS) {
        _state = HOLD;
        _stateStart = ms;
      }
      break;

    case HOLD:
      if (ms - _stateStart >= SERVO_HOLD_MS) {
        _servo.write(SERVO_REST_ANGLE);
        _state = TO_REST;
        _stateStart = ms;
      }
      break;

    case TO_REST:
      if (ms - _stateStart >= SERVO_RETURN_MS) {
#if SERVO_DETACH_WHEN_IDLE
        _servo.detach();
#endif
        _state = IDLE;
      }
      break;
  }
}

bool Dispenser::requestManual() {
  if (isBusy()) return false;
  _manualPending = true;
  return true;
}

void Dispenser::requestAuto(uint8_t scheduleId) {
  if (scheduleId < 1 || scheduleId > MAX_SCHEDULES) return;
  _pendingAutoMask |= (uint16_t)1 << scheduleId;
}

void Dispenser::cancelAuto(uint8_t scheduleId) {
  if (scheduleId < 1 || scheduleId > MAX_SCHEDULES) return;
  _pendingAutoMask &= ~((uint16_t)1 << scheduleId);
}

const char* Dispenser::stateName() const {
  switch (_state) {
    case IDLE: return "idle";
    case TO_DISPENSE: return "dispensing";
    case HOLD: return "holding";
    case TO_REST: return "returning";
    default: return "unknown";
  }
}

bool Dispenser::takeEvent(uint8_t& type, uint8_t& scheduleId) {
  if (!_eventPending) return false;
  type = _eventType;
  scheduleId = _eventId;
  _eventPending = false;
  return true;
}

void Dispenser::start(uint8_t scheduleId, bool manual) {
  if (!_servo.attached()) _servo.attach(PIN_SERVO);
  _servo.write(SERVO_DISPENSE_ANGLE);
  _state = TO_DISPENSE;
  _stateStart = millis();

  _eventPending = true;
  _eventType = manual ? EVENT_MANUAL_DISPENSE : EVENT_DISPENSED;
  _eventId = scheduleId;
}
