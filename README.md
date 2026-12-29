# Beat Flash (Android)

A small native Android app that listens to nearby sound through the phone microphone and briefly pulses the rear camera LED when it detects a strong beat/transient. It does not record or save audio.

## Build and install (easy route)
1. On a computer, install **Android Studio** (stable version) and open this `BeatFlash` folder.
2. Let Android Studio finish the Gradle sync. If prompted, install Android SDK Platform 35 and accept the license.
3. Connect your Android phone with a USB cable and enable **Developer options → USB debugging**.
4. Press **Run ▶** in Android Studio and choose your phone. Android will ask for microphone and camera permissions; allow them.

To make a shareable APK: **Build → Build Bundle(s) / APK(s) → Build APK(s)**. Android Studio will show the APK location (normally `app/build/outputs/apk/debug/app-debug.apk`). Copy it to your phone and open it; allow installation from that source if Android asks.

## Use
- Open **Beat Flash** and tap **START FLASH**.
- Play music through a speaker near the phone. Adjust sensitivity if it misses beats or flashes too often.
- Tap **STOP FLASH** to stop.

## Notes and limitations
- This is beat/transient detection based on microphone loudness, not full musical beat tracking. Bass-heavy tracks and noisy rooms may affect timing.
- Keep the phone's rear flash uncovered. Some devices limit rapid torch switching; the app uses short pulses and a cooldown.
- The app keeps the screen awake while open. It stops listening when the app leaves the foreground.
- Flashing lights can trigger seizures or discomfort. Do not use around anyone with photosensitive epilepsy, and do not look directly into the LED.
