# Sonnetcode
An Arduino coding IDE in ur pocket!!

## Get the APK
Push this folder to GitHub, open Actions > Build APK, download `Sonnetcode-apk`.
Release builds are signed with a key kept in the repository secrets `SIGNING_KEY` (the keystore as base64, alias `sonnet`) and `SIGNING_PASS`. Keep a private copy of that key: updates need it.

## Upload to a board
In the app: Code > Upload to board (Uno or Nano, USB OTG cable). Works offline: the AVR compiler and the libraries are packed into the APK by the build workflow. ESP32 upload also works offline: the app installs a small Sonnetcode runtime on the board once (whole numbers only, no add-on libraries). Motor shield blocks are for the Adafruit Motor Shield V1.
