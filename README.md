# Scorreggine

An Android port of the "Fart for fun" page from [mancioweb2](https://github.com/mancio/mancioweb2),
built with Kotlin and Jetpack Compose.

## Download

**[Download the latest APK](https://github.com/mancio/Scorreggine/releases/latest/download/Scorreggine.apk)**

All releases are on the [releases page](https://github.com/mancio/Scorreggine/releases).

### Install on your phone

1. Download `Scorreggine.apk` on the device.
2. Open it and allow installation from unknown sources when prompted.

Note: the APK is signed with a debug key, so Play Protect may show a warning.

## Features

- 14 named farts, each on its own button
- Random Fart
- Armageddon: 50 random farts, half a second apart
- Stop farting (spoiler: it does not stop anything)
- Every button has its own colour and picks a new one each time you press it
- EXIT button with a confirmation dialog

## Build from source

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34.0.0).

```bash
./gradlew assembleDebug      # debug APK
./gradlew assembleRelease    # release APK -> app/build/outputs/apk/release/
./gradlew installDebug       # install on a connected device or emulator
```

## Credits

Fart sounds and the poop artwork come from the original
[mancioweb2](https://github.com/mancio/mancioweb2) project.
