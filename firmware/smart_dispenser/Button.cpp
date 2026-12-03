#include "Button.h"

#include "Config.h"

void Button::begin() {
#if BUTTON_USE_PULLUP
  pinMode(PIN_BUTTON, INPUT_PULLUP);
#else
  pinMode(PIN_BUTTON, INPUT);
#endif
  _raw = readPressed();
  _stable = _raw;
  _lastChangeMs = millis();
}

void Button::loop() {
  bool raw = readPressed();
  if (raw != _raw) {
    _raw = raw;
    _lastChangeMs = millis();
  }

  if ((millis() - _lastChangeMs) >= BUTTON_DEBOUNCE_MS && _stable != _raw) {
    _stable = _raw;
    if (_stable) _pressedEvent = true;
  }
}

bool Button::takePressed() {
  bool pressed = _pressedEvent;
  _pressedEvent = false;
  return pressed;
}

bool Button::readPressed() const {
#if BUTTON_USE_PULLUP
  return digitalRead(PIN_BUTTON) == LOW;
#else
  return digitalRead(PIN_BUTTON) == HIGH;
#endif
}
