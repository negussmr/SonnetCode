# Sonnetcode
An Arduino coding IDE in ur pocket!!

## Get the APK
Push this folder to GitHub, open Actions > Build APK, download `Sonnetcode-apk`.
Builds are signed with `app/sonnet.keystore`, so updates keep your blocks. Use your own secret key before publishing to a store.

## Upload to a board
In the app: Code > Upload to board (Uno or Nano, USB OTG cable). Works offline: the AVR compiler and the libraries are packed into the APK by the build workflow. ESP32 upload also works offline: the app installs a small Sonnetcode runtime on the board once (whole numbers only, no add-on libraries). Motor shield blocks are for the Adafruit Motor Shield V1.
