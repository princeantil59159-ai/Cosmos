# Cosmos

Cosmos is an Android voice-assistant starter with an on-device wake-word listener and explicit permission controls. It does not declare internet access. Wake-word detection requires Android 12 or later and an installed on-device speech recognition service.

## Features

- Start and stop foreground microphone listening from the app.
- Detect the configured “Cosmos” wake word using Android on-device speech recognition.
- Optionally enable notification access from Android Settings. Cosmos does not save or log notification contents.
- Request call-answer permission only when the user chooses the call controls. Answering a call is always a user-initiated action.

Microphone and notification permissions are requested when starting the voice assistant. Listening keeps the microphone active and uses battery until stopped. Notification-listener access is granted separately in Android Settings. Call answering requests `ANSWER_PHONE_CALLS` only when requested.

The wake-word listener currently reports when it hears “Cosmos”; command handling is not configured yet.

## Build

Open the project in Android Studio or run `./gradlew :app:assembleDebug` with JDK 21 and Android SDK platform/build tools 36 installed. The **Build Cosmos Debug APK** GitHub Actions workflow builds and uploads the debug APK.
