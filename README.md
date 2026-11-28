# Airwave Companion

An unofficial Android companion app for the **Noise Airwave Max XR** headphones.

## Features
- **My Device:** connection status and battery level, plus live tiles for spatial audio (the phone's setting) and equalizer state.
- **Playback:** play/pause, previous/next, and a volume slider that follows volume changes from anywhere.
- **Sound:** a system-wide equalizer with 6 presets (Balanced, Bass Boost, Vocal, Rock, Pop, Movie) and a saved **Custom** curve, iOS-style vertical band sliders and bass boost. It keeps running in the background.
- **Liquid glass design** in light and dark themes (System / Light / Dark from the ••• menu), with swipeable pages and a sliding glass tab bar.

## Limitations
- **ANC and the headphones' own spatial audio** are switched only by the button on the headphones. The headphones don't report either state to the phone (checked with a full Bluetooth HCI capture), and their control channel needs a vendor key. So the app shows "Use button" for ANC.
- The equalizer uses Android's built-in audio effects. Some phones block the system-wide equalizer, but it still works with apps that support audio effects (Spotify, YouTube Music and most players).

## Build
- Open this folder in Android Studio and press Run, or
- `.\gradlew.bat assembleDebug` → `app\build\outputs\apk\debug\app-debug.apk`

Requires Android 8.0+ (minSdk 26). Built with Kotlin and Jetpack Compose.

## Credits
The headphone product photo comes from Noise (gonoise.com) and belongs to Noise. This project isn't affiliated with Noise.
