// Sonnetcode VM: the app installs this once, then sends block programs to it.
#include <Arduino.h>
#ifdef ESP32
#include <Preferences.h>
#include <BluetoothSerial.h>
#include <ESP32Servo.h>
BluetoothSerial bt;
Preferences store;
#define CAP 4000
#else
#include <EEPROM.h>
#include <SoftwareSerial.h>
#include <Servo.h>
SoftwareSerial bt(10, 11);
#define CAP 1000
#endif
Servo servo;
static uint8_t code[CAP], inbox[8], waiting, sp, latch, speedOf[4] = {255, 255, 255, 255};
static uint16_t len;
static bool fresh;
static int32_t vars[32], stack[24];

static void push(int32_t x) { if (sp < 24) stack[sp++] = x; }
static int32_t pop() { return sp ? stack[--sp] : 0; }

static void keep() {
#ifdef ESP32
  store.putBytes("p", code, len);
  store.putUShort("n", len);
#else
  EEPROM.put(0, len);
  for (uint16_t i = 0; i < len; i++) EEPROM.update(2 + i, code[i]);
#endif
}

static void restore() {
#ifdef ESP32
  store.begin("sonnet");
  len = store.getUShort("n", 0);
  if (len > CAP) len = 0;
  store.getBytes("p", code, len);
#else
  EEPROM.get(0, len);
  if (len > CAP) len = 0;
  for (uint16_t i = 0; i < len; i++) code[i] = EEPROM.read(2 + i);
#endif
}

static void receive() {
  uint8_t h[4];
  if (Serial.readBytes(h, 4) != 4 || h[0] != 'S' || h[1] != 'C') return;
  uint16_t n = h[2] | h[3] << 8;
  if (n > CAP) return;
  if (Serial.readBytes(code, n) != n) { len = 0; return; }
  len = n;
  keep();
  fresh = true;
  Serial.println("OK");
}

static void service() {
  while (Serial.available()) {
    int c = Serial.read();
    if (c == 0x7E) receive();
    else if (waiting < 8) inbox[waiting++] = c;
  }
}

static void hold(uint32_t ms) {
  uint32_t start = millis();
  while (!fresh && millis() - start < ms) service();
}

static int32_t readCM(int t, int e) {
  pinMode(t, OUTPUT);
  pinMode(e, INPUT);
  digitalWrite(t, LOW);
  delayMicroseconds(2);
  digitalWrite(t, HIGH);
  delayMicroseconds(10);
  digitalWrite(t, LOW);
  long us = pulseIn(e, HIGH, 30000);
  return us ? us / 58 : 999;
}

// direction: 0 stop, 1 forward, 2 backward, 3 left, 4 right
static void drive2(int d, int a, int b, int c, int e) {
  pinMode(a, OUTPUT);
  pinMode(b, OUTPUT);
  pinMode(c, OUTPUT);
  pinMode(e, OUTPUT);
  digitalWrite(a, d == 1 || d == 4);
  digitalWrite(b, d == 2 || d == 3);
  digitalWrite(c, d == 1 || d == 3);
  digitalWrite(e, d == 2 || d == 4);
}

// L293D motor shield v1 (Uno only): a 74HC595 sets direction, PWM sets speed
static void motorRun(uint8_t m, uint8_t dir) {
#ifndef ESP32
  static const uint8_t A[] = {2, 1, 5, 0}, B[] = {3, 4, 7, 6}, EN[] = {11, 3, 5, 6};
  pinMode(12, OUTPUT);
  pinMode(4, OUTPUT);
  pinMode(8, OUTPUT);
  pinMode(7, OUTPUT);
  digitalWrite(7, LOW);
  latch &= ~(_BV(A[m]) | _BV(B[m]));
  if (dir == 1) latch |= _BV(A[m]);
  if (dir == 2) latch |= _BV(B[m]);
  digitalWrite(12, LOW);
  shiftOut(8, 4, MSBFIRST, latch);
  digitalWrite(12, HIGH);
  pinMode(EN[m], OUTPUT);
  analogWrite(EN[m], dir == 4 ? 0 : speedOf[m]);
#endif
}

static int32_t call(uint8_t f) {
  static const uint8_t ARGS[] = {0, 2, 2, 1, 1, 2, 1, 1, 0, 0, 3, 1, 2, 5, 3, 1, 2, 2, 2, 2, 1, 1, 0, 5, 2, 2, 0, 0, 0, 0, 1};
  if (f > 30) return 0;
  int32_t x[5] = {0, 0, 0, 0, 0};
  for (int i = ARGS[f] - 1; i >= 0; i--) x[i] = pop();
  switch (f) {
    case 1: pinMode(x[0], x[1] == 2 ? INPUT_PULLUP : x[1] ? OUTPUT : INPUT); break;
    case 2: digitalWrite(x[0], x[1] != 0); break;
    case 3: return digitalRead(x[0]);
    case 4: return analogRead(x[0]);
    case 5: analogWrite(x[0], x[1]); break;
    case 6: hold(x[0]); break;
    case 7: delayMicroseconds(x[0]); break;
    case 8: return millis();
    case 9: return micros();
    case 10: if (x[2]) tone(x[0], x[1], x[2]); else tone(x[0], x[1]); break;
    case 11: noTone(x[0]); break;
    case 12: return random(x[0], x[1]);
    case 13: return map(x[0], x[1], x[2], x[3], x[4]);
    case 14: return x[0] < x[1] ? x[1] : x[0] > x[2] ? x[2] : x[0];
    case 15: return x[0] < 0 ? -x[0] : x[0];
    case 16: return x[0] < x[1] ? x[0] : x[1];
    case 17: return x[0] > x[1] ? x[0] : x[1];
    case 18: return pulseIn(x[0], x[1]);
    case 19: return readCM(x[0], x[1]);
    case 20: servo.attach(x[0]); break;
    case 21: servo.write(x[0]); break;
    case 22: servo.detach(); break;
    case 23: drive2(x[0], x[1], x[2], x[3], x[4]); break;
    case 24: speedOf[(x[0] - 1) & 3] = x[1]; break;
    case 25: motorRun((x[0] - 1) & 3, x[1]); break;
    case 26: return bt.available();
    case 27: return bt.read();
    case 28: return waiting;
    case 29: {
      if (!waiting) return -1;
      int32_t c = inbox[0];
      memmove(inbox, inbox + 1, --waiting);
      return c;
    }
    case 30: randomSeed(x[0]); break;
  }
  return 0;
}

static void run(uint16_t pc, uint16_t end) {
  while (pc < end) {
    service();
    if (fresh) return;
    uint8_t op = code[pc++];
    if (op == 0) return;
    if (op >= 5 && op <= 17) {
      int32_t b = pop(), a = pop(), r = 0;
      switch (op) {
        case 5: r = a + b; break;
        case 6: r = a - b; break;
        case 7: r = a * b; break;
        case 8: r = b ? a / b : 0; break;
        case 9: r = b ? a % b : 0; break;
        case 10: r = a == b; break;
        case 11: r = a != b; break;
        case 12: r = a < b; break;
        case 13: r = a > b; break;
        case 14: r = a <= b; break;
        case 15: r = a >= b; break;
        case 16: r = a && b; break;
        case 17: r = a || b; break;
      }
      push(r);
      continue;
    }
    switch (op) {
      case 1: push((int16_t)(code[pc] | code[pc + 1] << 8)); pc += 2; break;
      case 2: {
        uint32_t v = 0;
        for (int i = 3; i >= 0; i--) v = v << 8 | code[pc + i];
        push(v);
        pc += 4;
        break;
      }
      case 3: push(vars[code[pc++] & 31]); break;
      case 4: vars[code[pc++] & 31] = pop(); break;
      case 18:
      case 19: {
        int16_t offset = code[pc] | code[pc + 1] << 8;
        pc += 2;
        if (op == 18 || !pop()) pc += offset;
        break;
      }
      case 20: push(!pop()); break;
      case 21: push(-pop()); break;
      case 22: push(call(code[pc++])); break;
      case 23: pop(); break;
      case 24:
      case 25: {
        uint8_t flags = code[pc++];
        Print &out = (flags & 2) ? (Print &)bt : (Print &)Serial;
        if (op == 24) {
          uint8_t n = code[pc++];
          out.write(code + pc, n);
          pc += n;
        } else out.print(pop());
        if (flags & 1) out.println();
        break;
      }
    }
  }
}

static void start() {
  fresh = false;
  sp = 0;
  latch = 0;
  memset(vars, 0, sizeof vars);
  if (len < 3) return;
  if (code[0] & 1) {
#ifdef ESP32
    bt.begin("Sonnetcode");
#else
    bt.begin(9600);
#endif
  }
  run(3, 3 + (code[1] | code[2] << 8));
}

void setup() {
  Serial.begin(115200);
  restore();
  Serial.println("SC1");
  hold(1500);  // the app sends a new program in this window
  start();
}

void loop() {
  service();
  if (fresh) start();
  else if (len >= 3) run(3 + (code[1] | code[2] << 8), len);
}
