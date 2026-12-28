#!/bin/sh
# Runs on the build machine: collects the Arduino core and libraries into tools/src
set -e
arduino-cli core update-index
arduino-cli core install arduino:avr@1.8.6
arduino-cli lib update-index
arduino-cli lib install Servo LiquidCrystal Stepper "Adafruit NeoPixel" "DHT sensor library" "Adafruit Motor Shield library"
AVR="$(arduino-cli config get directories.data)/packages/arduino/hardware/avr/1.8.6"
LIB="$(arduino-cli config get directories.user)/libraries"
S="$(dirname "$0")/src"
rm -rf "$S"
mkdir -p "$S/lib"
cp -r "$AVR/cores/arduino" "$S/core"
cp -r "$AVR/variants/standard" "$S/variant"
for n in SoftwareSerial Wire EEPROM; do cp -r "$AVR/libraries/$n/src" "$S/lib/$n"; done
for n in Servo LiquidCrystal Stepper; do cp -r "$LIB/$n/src" "$S/lib/$n"; done
cp -r "$LIB/Adafruit_NeoPixel" "$LIB/DHT_sensor_library" "$LIB/Adafruit_Motor_Shield_library" "$S/lib/"
