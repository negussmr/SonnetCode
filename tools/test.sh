#!/bin/sh
# Runs in a clean ARM Alpine container (no compiler installed) and compiles the
# test sketches exactly the way the app does. Usage: test.sh <android abi>
set -e
ABI=$1
W=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p /tmp/tc /tmp/work
unzip -q $W/app/src/main/assets/tc-$ABI.zip -d /tmp/tc
for ino in $W/tools/test/*.ino; do
  { echo '#include <Arduino.h>'; cat "$ino"; } > /tmp/work/sketch.cpp
  rm -f /tmp/work/sketch.bin
  for tool in cc1plus as ld objcopy; do
    sed 's|@T@|/tmp/tc|g; s|@W@|/tmp/work|g' /tmp/tc/$tool.args |
      xargs $W/app/src/main/jniLibs/$ABI/libmusl.so --library-path /tmp/tc/lib /tmp/tc/bin/$tool
  done
  size=$(wc -c < /tmp/work/sketch.bin)
  echo "$ABI $(basename $ino): $size bytes"
  [ "$size" -gt 130 ]
  # byte 0 of an AVR program is the jump to startup code
  [ "$(od -An -tx1 -N2 /tmp/work/sketch.bin | tr -d ' ')" = 0c94 ]
done
