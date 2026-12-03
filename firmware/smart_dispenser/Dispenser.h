#pragma once

#include <Arduino.h>
#include <Servo.h>

class Dispenser {
 public:
  void begin();
  void loop();

  bool requestManual();
  void requestAuto(uint8_t scheduleId);
  void cancelAuto(uint8_t scheduleId);

  bool isBusy() const { return _state != IDLE || _manualPending || _pendingAutoMask != 0; }
  const char* stateName() const;

  bool takeEvent(uint8_t& type, uint8_t& scheduleId);

 private:
  enum State : uint8_t { IDLE, TO_DISPENSE, HOLD, TO_REST };

  Servo _servo;
  State _state = IDLE;
  uint32_t _stateStart = 0;
  uint16_t _pendingAutoMask = 0;
  bool _manualPending = false;

  bool _eventPending = false;
  uint8_t _eventType = 0;
  uint8_t _eventId = 0;

  void start(uint8_t scheduleId, bool manual);
};
