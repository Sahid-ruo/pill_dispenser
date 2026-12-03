#pragma once

#include <Arduino.h>

class Button {
 public:
  void begin();
  void loop();
  bool takePressed();
  bool isPressed() const { return _stable; }

 private:
  bool _raw = false;
  bool _stable = false;
  bool _pressedEvent = false;
  uint32_t _lastChangeMs = 0;
  bool readPressed() const;
};
