# Cosmos

Cosmos is an Android voice-assistant starter with an on-device wake-word listener and explicit permission controls. It does not declare internet access. Wake-word detection requires Android 12 or later and an installed on-device speech recognition service.

## Features

- Start and stop foreground microphone listening from the app.
- Detect the configured “Cosmos” wake word using Android on-device speech recognition.
- Answer time/date/help/stop commands locally; speech responses use an installed offline text-to-speech voice when available.
- Optionally read up to five active notification titles and text after notification access is enabled and the user asks. Content is read on demand and is not saved or logged.
- Answer calls only when phone-state and answer permissions are granted, a phone call is ringing, and the user confirms with a second wake-word command. The in-app answer button remains user-triggered.

Microphone and notification permissions are requested when starting the voice assistant. Listening keeps the microphone active and uses battery until stopped. Notification-listener access is granted separately in Android Settings. Phone-state and call-answer permissions are requested only from the call controls.

Cosmos pauses recognition while speaking so its own responses cannot satisfy a follow-up command. Sensitive voice actions require a high ASR confidence score; devices that do not provide confidence scores will not execute those actions. Call answering remains available through the in-app control. Notification readout may be audible to people nearby.

## Safety benchmark

Run `./gradlew :app:safetyBenchmark` to check wake-word prefixes, false-positive phrases, the exact command allowlist, confidence thresholds, and call-answer permission/ringing/confirmation gates. This is a deterministic policy benchmark, not an acoustic accuracy or adversarial-audio certification.

## Build

Open the project in Android Studio or run `./gradlew :app:assembleDebug` with JDK 21 and Android SDK platform/build tools 36 installed. The **Build Cosmos Debug APK** GitHub Actions workflow builds and uploads the debug APK.
