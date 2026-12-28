# Sonnetcode
An Arduino coding IDE in ur pocket!!

## Get the APK
Push this folder to GitHub, open Actions > Build APK, download `Sonnetcode-apk`.
Each debug build has a new signature, so uninstall the old app before updating.

## Upload to a board
In the app: Code > Upload to board (Uno or Nano, USB OTG cable). Works offline: the AVR compiler and the libraries are packed into the APK by the build workflow. ESP32 upload still needs internet and a GitHub token. Motor shield blocks are for the Adafruit Motor Shield V1.
