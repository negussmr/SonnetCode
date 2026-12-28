#include <Servo.h>
Servo servo;
#include <AFMotor.h>
AF_DCMotor m1(1);
AF_DCMotor m2(2);
#include <SoftwareSerial.h>
SoftwareSerial bt(10, 11);
char cmd = 0;
int button = 0;
int sensor = 0;
unsigned long now = 0;
int x = 0;
float y = 0;
int n = 0;
int c = 0;
long distance = 0;
float temp = 0;
int motion = 0;
unsigned long pulse = 0;
unsigned long took = 0;
float d = 0;
int light = 0;
int angle = 0;
float volts = 0;
int line = 0;

long readCM(int t, int e) {
  pinMode(t, OUTPUT);
  pinMode(e, INPUT);
  digitalWrite(t, LOW);
  delayMicroseconds(2);
  digitalWrite(t, HIGH);
  delayMicroseconds(10);
  digitalWrite(t, LOW);
  long us = pulseIn(e, HIGH, 30000);
  return us ? us / 58 : 999;  // 999 = no echo
}

void drive2(String d, int a, int b, int c, int e) {
  pinMode(a, OUTPUT);
  pinMode(b, OUTPUT);
  pinMode(c, OUTPUT);
  pinMode(e, OUTPUT);
  digitalWrite(a, d == "forward" || d == "right");
  digitalWrite(b, d == "backward" || d == "left");
  digitalWrite(c, d == "forward" || d == "left");
  digitalWrite(e, d == "backward" || d == "right");
}

void setup() {
  bt.begin(9600);
}

void loop() {
  pinMode(13, OUTPUT);
  digitalWrite(13, HIGH);
  pinMode(LED_BUILTIN, OUTPUT);
  digitalWrite(LED_BUILTIN, HIGH);
  digitalWrite(13, !digitalRead(13));
  analogWrite(9, 128);
  button = digitalRead(2);
  sensor = analogRead(A0);
  delay(1000);
  delayMicroseconds(10);
  now = millis();
  now = micros();
  if ((analogRead(A0)) == (500)) {
  }
  else if ((analogRead(A0)) == (500)) {
  }
  else {
  }
  if (digitalRead(2) == LOW) {
  }
  if ((digitalRead(2) == LOW) && (digitalRead(3) == LOW)) {
  }
  for (int r1 = 0; r1 < 10; r1++) {
  }
  for (int i = 0; i <= 255; i += 5) {
  }
  for (int i = 255; i >= 0; i -= 5) {
  }
  while ((analogRead(A0)) == (500)) {
  }
  while (digitalRead(2) != LOW) {}
  while (true) {
  }
  x = 0;
  y = 0.5;
  x += 1;
  x = (1) + (1);
  x = map(512, 0, 1023, 0, 255);
  x = constrain(300, 0, 255);
  x = random(1, (100) + 1);
  x = abs(-5);
  Serial.begin(9600);
  Serial.println("Hello");
  Serial.print("Value: ");
  Serial.println(millis());
  n = Serial.parseInt();
  c = Serial.read();
  if (Serial.available() > 0) {
  }
  tone(8, 262);
  tone(8, 1000, 200);
  delay(200);
  noTone(8);
  distance = readCM(9, 10);
  temp = analogRead(A0) * 500.0 / 1024.0;
  motion = digitalRead(7);
  servo.attach(9);
  servo.write(90);
  servo.detach();
  m1.setSpeed(200);
  m1.run(FORWARD);
  // my note
  return;
  digitalWrite(13, HIGH);
  delayMicroseconds(10);
  digitalWrite(13, LOW);
  digitalWrite(13, HIGH);
  delay(500);
  digitalWrite(13, LOW);
  delay(500);
  for (int p = 2; p <= 9; p++) pinMode(p, OUTPUT);
  for (int p = 2; p <= 9; p++) digitalWrite(p, HIGH);
  pulse = pulseIn(2, HIGH);
  shiftOut(11, 12, MSBFIRST, 255);
  delay(2 * 1000UL);
  for (static unsigned long prev1 = 0; millis() - prev1 >= 1000; prev1 = millis()) {
  }
  took = millis() - (0);
  if (!(digitalRead(2))) {
  }
  if ((analogRead(A0)) >= (100) && (analogRead(A0)) <= (500)) {
  }
  if (digitalRead(2) == LOW) {
  }
  if (readCM(9, 10) < (20)) {
  }
  x = sqrt(16);
  x = round(pow(2, 3));
  x = min(1, 2);
  x = max(1, 2);
  y = sin((90) * 0.01745329);
  x++;
  x--;
  randomSeed(analogRead(A5));
  Serial.print("Temp: ");
  Serial.println(millis());
  d = Serial.parseFloat();
  Serial.write(65);
  while (Serial.available() == 0) {}
  for (int f = 400; f <= 1000; f += 20) { tone(8, f); delay(10); }
  noTone(8);
  tone(8, 523);
  delay(120);
  tone(8, 784);
  delay(250);
  noTone(8);
  light = map(analogRead(A0), 0, 1023, 0, 100);
  angle = map(analogRead(A0), 0, 1023, 0, 180);
  volts = analogRead(A0) * 5.0 / 1023.0;
  m1.setSpeed(200);
  m2.setSpeed(200);
  m1.run(FORWARD);
  m2.run(FORWARD);
  m1.setSpeed(200);
  m2.setSpeed(200);
  m1.run(BACKWARD);
  m2.run(BACKWARD);
  m1.setSpeed(180);
  m2.setSpeed(180);
  m1.run(BACKWARD);
  m2.run(FORWARD);
  m1.setSpeed(180);
  m2.setSpeed(180);
  m1.run(FORWARD);
  m2.run(BACKWARD);
  m1.run(RELEASE);
  m2.run(RELEASE);
  for (int a = 0; a <= 180; a++) { servo.write(a); delay(15); }
  drive2("forward", 4, 5, 12, 13);
  m1.setSpeed(150);
  m2.setSpeed(150);
  m1.run(digitalRead(2) == HIGH ? BACKWARD : FORWARD);
  m2.run(digitalRead(3) == HIGH ? BACKWARD : FORWARD);
  line = digitalRead(2);
  if (bt.available()) cmd = bt.read();
  if (cmd == 'F') {
  }
  bt.println("Hello");
}
