#include "Buzzer.h"

#include "Config.h"

void Buzzer::begin() {
  pinMode(PIN_BUZZER, OUTPUT);
  setOutput(false);
}

void Buzzer::start() {
  if (_active) return;
  _active = true;
  _beepCount = 0;
  _on = true;
  _lastToggleMs = millis();
  setOutput(true);
}

void Buzzer::stop() {
  _active = false;
  _on = false;
  _beepCount = 0;
  setOutput(false);
}

void Buzzer::loop() {
  if (!_active) return;

  uint32_t elapsed = millis() - _lastToggleMs;
  if (_on) {
    if (elapsed >= BUZZER_ON_MS) {
      _on = false;
      _beepCount++;
      _lastToggleMs = millis();
      setOutput(false);
    }
    return;
  }

  uint16_t waitMs = (_beepCount >= BUZZER_BEEPS) ? BUZZER_PAUSE_MS : BUZZER_OFF_MS;
  if (elapsed >= waitMs) {
    if (_beepCount >= BUZZER_BEEPS) _beepCount = 0;
    _on = true;
    _lastToggleMs = millis();
    setOutput(true);
  }
}

void Buzzer::setOutput(bool on) {
#if BUZZER_ACTIVE
  digitalWrite(PIN_BUZZER, on ? HIGH : LOW);
#else
  if (on) {
    tone(PIN_BUZZER, BUZZER_FREQ_HZ);
  } else {
    noTone(PIN_BUZZER);
  }
#endif
}
