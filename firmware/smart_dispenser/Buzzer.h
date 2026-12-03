#pragma once

#include <Arduino.h>

class Buzzer {
 public:
  void begin();
  void start();
  void stop();
  void loop();
  bool isActive() const { return _active; }

 private:
  bool _active = false;
  bool _on = false;
  uint8_t _beepCount = 0;
  uint32_t _lastToggleMs = 0;

  void setOutput(bool on);
};
