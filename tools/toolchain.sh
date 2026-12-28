#!/bin/sh
# Runs inside an ARM Alpine container: packs the AVR compiler into the app.
# Usage: toolchain.sh <android abi>
set -e
ABI=$1
W=$(cd "$(dirname "$0")/.." && pwd)
apk add --no-cache gcc-avr avr-libc binutils-avr zip
S=$W/tools/src
T=/tmp/tc
rm -rf $T
mkdir -p $T/bin $T/lib $T/inc/lib $T/link /tmp/obj

# compiler programs and the shared libraries they need
cp -L "$(avr-g++ -print-prog-name=cc1plus)" $T/bin/cc1plus
for t in as ld objcopy; do cp -L /usr/bin/avr-$t $T/bin/$t; done
for f in $T/bin/*; do ldd "$f" | awk '$2 == "=>" {print $1, $3}'; done | sort -u |
  while read name path; do cp -L "$path" $T/lib/$name; done

# headers
cp -r "$(avr-g++ -print-file-name=include)" $T/inc/gcc
cp -r "$(avr-g++ -print-file-name=include-fixed)" $T/inc/fixed || true
cp -r /usr/avr/include $T/inc/avr
cp -r $S/core $S/variant $T/inc/
cp -r $S/lib/. $T/inc/lib/

# startup code and C libraries for the ATmega328P
M=-mmcu=atmega328p
for f in crtatmega328p.o libatmega328p.a libc.a libm.a; do cp -L "$(avr-gcc $M -print-file-name=$f)" $T/link/$f; done
cp -L "$(avr-gcc $M -print-libgcc-file-name)" $T/link/libgcc.a
if [ -d /usr/avr/lib/ldscripts ]; then cp -r /usr/avr/lib/ldscripts $T/link/; fi

# the Arduino core and libraries, compiled once here
L=$S/lib
INC="-I$S/core -I$S/variant"
for d in SoftwareSerial Wire EEPROM Servo LiquidCrystal Stepper Adafruit_NeoPixel DHT_sensor_library Adafruit_Motor_Shield_library; do INC="$INC -I$L/$d"; done
DEF="$M -Os -ffunction-sections -fdata-sections -DF_CPU=16000000L -DARDUINO=10819 -DARDUINO_AVR_UNO -DARDUINO_ARCH_AVR"
CXX="-std=gnu++11 -fpermissive -fno-exceptions -fno-threadsafe-statics"
n=0
for f in $S/core/*.c $S/core/*.cpp $S/core/*.S $L/SoftwareSerial/*.cpp $L/Wire/*.cpp $L/Wire/utility/*.c \
         $L/Servo/avr/Servo.cpp $L/LiquidCrystal/LiquidCrystal.cpp $L/Stepper/Stepper.cpp \
         $L/Adafruit_NeoPixel/Adafruit_NeoPixel.cpp $L/DHT_sensor_library/DHT.cpp $L/Adafruit_Motor_Shield_library/AFMotor.cpp; do
  n=$((n + 1))
  case $f in
    *.cpp) avr-g++ $DEF $CXX $INC -c "$f" -o /tmp/obj/$n.o ;;
    *.c) avr-gcc $DEF -std=gnu11 $INC -c "$f" -o /tmp/obj/$n.o ;;
    *.S) avr-gcc $DEF -x assembler-with-cpp $INC -c "$f" -o /tmp/obj/$n.o ;;
  esac
done
avr-ar rcs $T/link/libarduino.a /tmp/obj/*.o

# Command lines the app runs for a sketch, one argument per line.
# @T@ = toolchain folder, @W@ = work folder
{
  printf '%s\n' -quiet -nostdinc -mn-flash=1 -mmcu=avr5 -D__AVR_ATmega328P__ -D__AVR_DEVICE_NAME__=atmega328p \
    -DF_CPU=16000000L -DARDUINO=10819 -DARDUINO_AVR_UNO -DARDUINO_ARCH_AVR \
    -Os -ffunction-sections -fdata-sections $CXX
  for d in gcc fixed avr core variant; do printf '%s\n' -isystem @T@/inc/$d; done
  for d in $T/inc/lib/*; do printf '%s\n' -isystem "@T@/inc/lib/$(basename $d)"; done
  printf '%s\n' @W@/sketch.cpp -o @W@/sketch.s
} > $T/cc1plus.args
printf '%s\n' -mmcu=avr5 @W@/sketch.s -o @W@/sketch.o > $T/as.args
printf '%s\n' -mavr5 -Tdata 0x800100 --gc-sections -T @T@/link/ldscripts/avr5.xn -o @W@/sketch.elf @T@/link/crtatmega328p.o @W@/sketch.o \
  @T@/link/libarduino.a --start-group @T@/link/libgcc.a @T@/link/libm.a @T@/link/libc.a @T@/link/libatmega328p.a --end-group > $T/ld.args
printf '%s\n' -O binary -R .eeprom @W@/sketch.elf @W@/sketch.bin > $T/objcopy.args

mkdir -p $W/app/src/main/jniLibs/$ABI $W/app/src/main/assets
# Android only runs programs shipped as libraries, so the loader goes there
cp -L /lib/ld-musl-*.so.1 $W/app/src/main/jniLibs/$ABI/libmusl.so
rm -f $W/app/src/main/assets/tc-$ABI.zip
(cd $T && zip -qr9 $W/app/src/main/assets/tc-$ABI.zip .)
