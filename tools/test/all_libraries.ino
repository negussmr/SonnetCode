#include <EEPROM.h>
#include <SoftwareSerial.h>
SoftwareSerial bt(10, 11);
#include <Wire.h>
#include <LiquidCrystal.h>
LiquidCrystal lcd(12, 11, 5, 4, 3, 2);
#include <Stepper.h>
Stepper stepper(2048, 8, 10, 9, 11);
#include <Adafruit_NeoPixel.h>
Adafruit_NeoPixel strip(8, 6, NEO_GRB + NEO_KHZ800);
#include <DHT.h>
DHT dht(2, DHT11);
int saved = 0;
int c = 0;
float t = 0;
float h = 0;

void setup() {
  bt.begin(9600);
  Wire.begin();
  lcd.begin(16, 2);
  strip.begin();
  dht.begin();
}

void loop() {
  EEPROM.update(0, 0);
  saved = EEPROM.read(0);
  bt.println("Hello");
  bt.println(millis());
  if (bt.available() > 0) {
  }
  c = bt.read();
  Wire.beginTransmission(8);
  Wire.write(0);
  Wire.endTransmission();
  Wire.requestFrom(8, 1);
  lcd.print("Hello");
  lcd.print(millis());
  lcd.setCursor(0, 1);
  lcd.clear();
  stepper.setSpeed(10);
  stepper.step(512);
  strip.setPixelColor(0, 0, 255, 255);
  strip.show();
  strip.clear();
  strip.setBrightness(50);
  t = dht.readTemperature();
  h = dht.readHumidity();
}
