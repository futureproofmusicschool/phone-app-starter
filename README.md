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

You do not need to. Here is how to start:

1. Make a new, empty folder on your computer, for example on your Desktop,
   called "Pocket Studio".
2. Open that folder in the **Claude desktop app** (in the Code tab) or the
   **ChatGPT desktop app** (in Codex mode).
3. Paste this message and send it:

```
I'm a musician and I've never written code. Please download a fresh copy of
https://github.com/futureproofmusicschool/phone-app-starter into this folder,
without its Git history, so the files sit directly in this folder and not in
a subfolder. Then read START-HERE.md and follow it. Help me get the app
running on my phone, one step at a time, in plain words.
```

The AI will ask what phone and computer you have, help you install what
you need, and make the code changes for you. You click Run.

Prefer to download it yourself? On the GitHub page click Code, then
Download ZIP, unzip it (on Windows: right-click, Extract All), and open the
folder that has START-HERE.md directly inside it.

What you need:

- **iPhone app:** a Mac that can run the current Xcode (in December 2026,
  Xcode 27.3 needs macOS Tahoe 26.6 or later), and an iPhone with iOS 17 or
  later.
- **Android app:** a Mac or a Windows PC, and an Android phone with
  Android 8.0 or later.

## For developers

| | iPhone | Android |
|---|---|---|
| Language and UI | Swift, SwiftUI | Kotlin, Jetpack Compose |
| Audio | AVAudioEngine | AudioTrack, AudioRecord |
| Minimum OS | iOS 17 | Android 8.0 (API 26) |
| Open with | `ios/PocketStudio.xcodeproj` (Xcode 16 or newer; the current Xcode 27.3 needs macOS Tahoe 26.6 or later) | the `android` folder in Android Studio |
| Third-party code | none | AndroidX and Compose only |

- **DSP is pure and shared in design.** `ios/PocketStudio/DSP` and
  `android/app/src/main/java/com/example/pocketstudio/dsp` hold the same
  maths in Swift and Kotlin: YIN pitch detection, a bilinear-transform
  A-weighting filter with exponential time weighting, and a metronome
  scheduler that places click N at `round(N * 60 * sampleRate / bpm)`
  samples so it never drifts. Clicks are rendered inside the audio stream,
  not by UI timers.
- **Tests** run without a phone. iPhone: `scripts/test-ios-dsp.sh` (runs
  `swift test` on the small package in `ios/DSPTestPackage`, whose sources
  are links to the app's DSP and test folders; it also works with only the
  Command Line Tools) or
  Product, Test in Xcode. Android: `./gradlew testDebugUnitTest` in
  `android/`. Both check pitch within 3 cents (41.2 Hz to 1200 Hz with
  harmonics, a weak fundamental and light noise), no note for silence and
  noise, A-weighting within 1 dB of the IEC 61672 table, sample-exact
  clicks over 10 minutes at odd tempos and block sizes, and tap tempo. The
  iPhone tests also cover the audio session decisions
  (`AudioRoutingPolicy`), including an interruption that never ends.
- **Project file.** The Xcode project uses synchronized folders, so new
  files appear in Xcode without editing the project. `ios/project.yml` is
  the XcodeGen spec it was generated from; XcodeGen is optional.
- **Signing.** Automatic signing with no team set, placeholder bundle ID
  `com.example.pocketstudio`. Change it before running on a device.
- **CI.** `.github/workflows/ci.yml` builds and tests both apps.

## Licence

MIT. See [LICENSE](LICENSE).
