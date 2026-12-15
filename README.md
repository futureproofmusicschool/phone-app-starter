# Pocket Studio: a phone app starter for musicians

A small, free app you can change into your own, for iPhone and Android.
It has three tools a musician uses every day:

- **Metronome:** 30 to 300 BPM, tap tempo, beats per bar with an accented
  first beat. Rock steady timing, and it keeps going with the screen locked.
- **Tuner:** listens through the microphone and shows the note, octave and
  how many cents sharp or flat you are, from low bass E (41 Hz) up to about
  1200 Hz. A4 reference adjustable from 430 to 450 Hz.
- **Decibel meter:** A-weighted level with fast and slow response, peak
  hold and a calibration offset. Phone microphones are not measuring
  instruments, so readings are approximate and not for hearing safety
  decisions.

The app makes no internet requests, has no accounts and collects nothing.

## Never coded before?

You do not need to. Download this folder, open it in the **Claude** or
**ChatGPT** desktop app, and paste this message:

```
I'm a musician and I've never written code. This folder is a phone app
called Pocket Studio. Please read START-HERE.md first and follow it.
Then help me get the app running on my phone, one step at a time, in
plain words. After that I'd like to change it into my own app.
```

The AI will ask what phone and computer you have, help you install what
you need, and make the code changes for you. You click Run.

You need a Mac to build the iPhone version. The Android version builds on
a Mac or a Windows PC.

## For developers

| | iPhone | Android |
|---|---|---|
| Language and UI | Swift, SwiftUI | Kotlin, Jetpack Compose |
| Audio | AVAudioEngine | AudioTrack, AudioRecord |
| Minimum OS | iOS 17 | Android 8.0 (API 26) |
| Open with | `ios/PocketStudio.xcodeproj` (Xcode 16 or newer) | the `android` folder in Android Studio |
| Third-party code | none | AndroidX and Compose only |

- **DSP is pure and shared in design.** `ios/PocketStudio/DSP` and
  `android/app/src/main/java/com/example/pocketstudio/dsp` hold the same
  maths in Swift and Kotlin: YIN pitch detection, a bilinear-transform
  A-weighting filter with exponential time weighting, and a metronome
  scheduler that places click N at `round(N * 60 * sampleRate / bpm)`
  samples so it never drifts. Clicks are rendered inside the audio stream,
  not by UI timers.
- **Tests** run without a phone. iPhone: `scripts/test-ios-dsp.sh` (uses
  `swift test` on a Mac, also works with only the Command Line Tools) or
  Product, Test in Xcode. Android: `./gradlew testDebugUnitTest` in
  `android/`. Both check pitch within 3 cents (41.2 Hz to 1200 Hz with
  harmonics, a weak fundamental and light noise), no note for silence and
  noise, A-weighting within 1 dB of the IEC 61672 table, sample-exact
  clicks over 10 minutes at odd tempos and block sizes, and tap tempo.
- **Project file.** The Xcode project uses synchronized folders, so new
  files appear in Xcode without editing the project. `ios/project.yml` is
  the XcodeGen spec it was generated from; XcodeGen is optional.
- **Signing.** Automatic signing with no team set, placeholder bundle ID
  `com.example.pocketstudio`. Change it before running on a device.
- **CI.** `.github/workflows/ci.yml` builds and tests both apps.

## Licence

MIT. See [LICENSE](LICENSE).
