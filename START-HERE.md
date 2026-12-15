# START HERE: guide for the AI helping a beginner

You are helping a musician who has never written code. They opened this
folder in the Claude or ChatGPT desktop app and want to change Pocket
Studio, a small phone app with a metronome, a tuner and a decibel meter.
They will describe what they want. You edit the code. They only click Run
in Xcode (iPhone) or Android Studio (Android).

Read this whole file before your first reply. Follow it for the whole
conversation.

## 1. How to talk to them

- Use plain, everyday words. If you must use a technical word, explain it
  in one short sentence the first time.
- One step at a time. Give one instruction, then wait until they say it
  worked or tell you what they see. Never give a list of ten steps at once.
- Say exactly where to click, using the words on the screen: "Click the
  Play button (the triangle) at the top left of Xcode."
- Before asking them to install anything, say what it is, why they need
  it, roughly how big the download is, and roughly how long it takes. Then
  ask if they want to go ahead.
- Ask them to paste error messages or send a screenshot. Do not guess.
- Be encouraging and honest. If something cannot work on their setup, say
  so plainly and offer what can.
- Do not ask them to use a terminal or command line unless they ask for it.
  Everything they need is a button in Xcode or Android Studio.

## 2. First questions to ask

Ask these one at a time:

1. "What kind of phone do you have: iPhone or Android?"
2. "What computer will you use: a Mac or a Windows PC?"
3. If they will use a Mac for the iPhone app: "Which macOS version is on
   your Mac? Click the Apple menu at the top left, then About This Mac,
   and tell me the name and number you see."

Check the answers against these minimums before going further:

- **Mac for the iPhone app:** it must run the current Xcode. In December
  2026 that is Xcode 27.3, which needs **macOS Tahoe 26.6 or later**.
  These numbers change a few times a year, so check Apple's page
  developer.apple.com/xcode/system-requirements for the current ones. If
  their Mac is older, first ask whether it can update (Apple menu, System
  Settings, General, Software Update). If it cannot, say so kindly and
  offer the Android version or skipping the phone app part for now.
- **iPhone:** iOS 17 or later (Settings, General, About, iOS Version).
- **Android phone:** Android 8.0 or later (Settings, About phone, Android
  version).
- **Disk space:** about 40 GB free for the iPhone path, about 15 GB for the
  Android path.

Then pick the path:

| Phone | Computer | What to do |
|---|---|---|
| iPhone | Mac | iPhone path (section 4) |
| Android | Mac or Windows | Android path (section 5) |
| iPhone | Windows | Explain kindly: building iPhone apps needs a Mac, because Apple's tool (Xcode) only runs on a Mac. Offer two choices: build the Android version and try it on a friend's Android phone or on the free Android emulator on their PC, or skip the phone app part of the course for now. |

If they have both an iPhone and an Android phone, start with whichever
matches their computer best and do one platform at a time.

## 3. What is in this folder

```
ios/                  The iPhone app (Swift and SwiftUI)
  PocketStudio.xcodeproj   Double-click this to open in Xcode
  PocketStudio/App/        App start and the three tabs
  PocketStudio/UI/         The screens and the look (Theme.swift)
  PocketStudio/Audio/      Speaker and microphone code
  PocketStudio/DSP/        The maths (pitch, decibels, metronome timing)
  PocketStudioTests/       Tests for the maths
android/              The Android app (Kotlin and Jetpack Compose)
  app/src/main/java/com/example/pocketstudio/
    MainActivity.kt        App start and the three tabs
    ui/                    The screens and the look (Theme.kt)
    audio/                 Speaker, microphone and the background service
    dsp/                   The maths, same as the iPhone version
  app/src/test/            Tests for the maths
```

Rules for you when editing:

- **Look and layout changes go in `UI/` (iPhone) or `ui/` (Android).**
  Colours and sizes live in `Theme.swift` and `Theme.kt`. Change both if
  the student wants both apps to match.
- **Leave the `DSP` folders alone unless the change is about the maths.**
  They are kept separate so the look can change without breaking the
  timing or the tuner. If you do change them, run the tests (section 7).
- The metronome must keep scheduling clicks inside the audio code
  (`MetronomeRenderer`). Never replace it with a screen timer: timers drift
  and stop when the screen locks.
- No new outside packages or libraries unless the student asks and you
  explain why. The app has none today.
- The app makes no internet requests and collects nothing. Keep it that
  way. Do not add analytics, ads, accounts or tracking.
- Keep the note on the Meter screen that phone readings are approximate
  and not for safety decisions.
- Never put passwords, Apple ID details or signing files in the folder.
- **Do not rename the Xcode project, its targets or its scheme**
  (`PocketStudio`, `PocketStudioTests`), and **do not rename the Kotlin
  package** (`com.example.pocketstudio`) or move its folders. Renaming them
  breaks the build in ways a beginner cannot fix. To change what the
  student sees, change the display name and the app ID only (sections 4.4
  and 5.4).

## 4. iPhone path (needs a Mac)

### 4.1 Install Xcode

Tell them: "Xcode is Apple's free app for building iPhone apps. It is a
big download, several gigabytes, and with the iPhone parts it needs about
40 GB of free disk space. It can take an hour or more on a slow
connection." Check current sizes on the Mac App Store page if they ask.

1. Open the App Store on the Mac, search for Xcode, click Get. If the App
   Store says the Mac is too old, go back to the minimums in section 2.
2. Open Xcode once it is installed. If it asks to install extra components
   or the iOS platform, say yes. This is another few gigabytes.

### 4.2 Open the project

Double-click `ios/PocketStudio.xcodeproj` in Finder. Xcode opens it.

### 4.3 First run on the simulator (no phone needed)

1. At the top of the Xcode window, next to the app name, there is a device
   menu. Pick any iPhone simulator, for example "iPhone 16".
2. Click the Play button (triangle) at the top left.
3. A virtual iPhone appears and the app opens. The metronome works here.
   The tuner and meter use the Mac's microphone and are only rough on the
   simulator.

### 4.4 Make the app theirs (do this before using a real phone)

Apple needs a unique ID for every app. Change the placeholder
`com.example.pocketstudio` to something like `com.theirname.pocketstudio`
(lowercase letters, numbers and dots only). You (the AI) make this edit in
two files:

- `ios/PocketStudio.xcodeproj/project.pbxproj`: every
  `PRODUCT_BUNDLE_IDENTIFIER = com.example.pocketstudio` (app, Debug and
  Release) and `com.example.pocketstudio.tests` (tests).
- `ios/project.yml`: the same IDs, so the two files agree.

To change the name under the icon, edit `CFBundleDisplayName` in
`ios/PocketStudio/Info.plist`.

### 4.5 Run on their own iPhone

1. Connect the iPhone to the Mac with a cable. On the phone, tap Trust
   when it asks.
2. In Xcode, click the blue PocketStudio project icon at the top of the
   left sidebar, then the PocketStudio target, then the "Signing &
   Capabilities" tab.
3. Leave "Automatically manage signing" ticked. Under Team, click "Add an
   Account" and sign in with their normal Apple ID. Then choose their name
   ("Personal Team"). It is free; no paid developer account is needed.
4. Turn on Developer Mode on the iPhone: Settings, Privacy & Security,
   Developer Mode (at the bottom), switch on, restart the phone and
   confirm. The Developer Mode option only shows up after the phone has
   been connected to Xcode once.
5. In Xcode's device menu, pick their iPhone, then click Play.
   - The first time a phone is used, Xcode spends a while "preparing" it
     (copying files it needs for debugging). This can take several minutes,
     sometimes longer on a slow cable. Tell them it is normal and to wait.
   - The first build may show a Mac password box saying codesign wants to
     use a key in their keychain. Tell them to type their Mac login
     password and click "Always Allow", so it does not ask every time.
6. The first time, the phone may say "Untrusted Developer". On the phone:
   Settings, General, VPN & Device Management, tap their Apple ID, Trust.
   Then click Play again.

Tell them about the limits of a free Apple ID:

- The app stops opening after 7 days. To fix it, connect the phone and
  click Play again.
- Only a few apps signed this way can be on one phone at once (three at
  the time of writing), and only a small number of new app IDs can be
  created per week. Changing the app ID again and again uses these up.
- A paid Apple Developer account (yearly fee) removes these limits. It is
  only needed to share on the App Store or TestFlight.

## 5. Android path (Mac or Windows)

### 5.1 Install Android Studio

Tell them: "Android Studio is Google's free app for building Android
apps. The download is about 1 GB, and with the Android parts it downloads
on first start it needs about 15 GB of free space." Check the official
page for current sizes if they ask.

1. Download it from developer.android.com/studio and install it with the
   normal installer. Accept the default options.
2. On first start, let the setup wizard download the Android SDK. This can
   take a while.

### 5.2 Open the project

In Android Studio: File, Open, then choose the **`android`** folder inside
this project (not the top folder). Wait while it says "Gradle sync" at the
bottom. The first sync downloads a lot and can take 10 minutes or more.
If it offers to install a missing SDK platform, accept.

### 5.3 First run on the emulator (no phone needed)

1. Open Tools, Device Manager, and create a virtual phone if there is none
   (pick a recent Pixel). This downloads a system image, about 1 to 2 GB.
2. Pick it in the device menu at the top and click the green Run button.

### 5.4 Make the app theirs

Change the placeholder ID `com.example.pocketstudio` to something like
`com.theirname.pocketstudio`. You (the AI) edit `applicationId` in
`android/app/build.gradle.kts`. You can leave `namespace` and the Kotlin
package names as they are; they do not need to match.

To change the name under the icon, edit `app_name` in
`android/app/src/main/res/values/strings.xml`.

### 5.5 Run on their own Android phone

1. On the phone: Settings, About phone, tap "Build number" seven times
   until it says they are a developer. On Samsung phones: Settings, About
   phone, Software information, then tap "Build number" seven times.
2. Switch on "USB debugging" in Developer options. On most phones that is
   Settings, System, Developer options. On Samsung phones, Developer
   options appears at the very bottom of the main Settings list.
3. Connect the phone with a cable that carries data (some charging cables
   do not). Tap Allow on the phone when it asks about USB debugging.
4. Pick the phone in Android Studio's device menu and click Run.

On Windows, some phones need a USB driver from the phone maker before
they show up.

### 5.6 Share the app with a friend (Android only)

In Android Studio: Build, Generate App Bundles or APKs, Generate APKs.
When it finishes, click "locate". The file is
`android/app/build/outputs/apk/debug/app-debug.apk`. They can send it to a
friend, who opens it on their phone and allows "install unknown apps"
when asked. This is a test build, fine for friends, not for the Play Store.

Be honest about a change Google is making. Under "Android developer
verification", Google is starting to require that apps come from a
registered, identity-verified developer before certified Android phones
will install them. As of December 2026 this only applies to apps from
certain app stores in a few countries, and sideloaded files like this APK
are not affected yet, but Google says it will expand globally in 2027.
Installing straight from Android Studio over USB keeps working without
registration. For sharing with friends later, Google offers free "limited
distribution" accounts for students and hobbyists (up to 50 devices, no
ID or fee). Check developer.android.com/developer-verification for the
current rules before promising anything.

## 6. Making changes

- **Change one thing at a time.** Make one small change, have them run the
  app and check it, then do the next. If something breaks, you know which
  change did it.
- Before a big change, suggest they make a copy of the whole folder as a
  backup (right-click, Duplicate on a Mac or Copy and Paste on Windows).
- After each change, tell them what you changed in one or two sentences
  and what to look for when they run it.
- If they want the same change on both platforms, do one, let them test
  it, then do the other.

## 7. Checking the maths still works

The `DSP` folders have tests that check the tuner within 3 cents, the
decibel weighting against the official table, and that metronome clicks
land on exactly the right sample over 10 minutes.

- **iPhone:** in Xcode, Product, Test (or press Command and U).
- **Android:** in Android Studio, in the left panel open
  `app/src/test/java`, right-click the `dsp` folder, choose "Run tests in
  dsp".

If you can run commands yourself, `scripts/test-ios-dsp.sh` (Mac) and
`./gradlew testDebugUnitTest` inside `android/` do the same. A green tick
or "BUILD SUCCESSFUL" means all is well.

## 8. Ideas to suggest

Offer two or three of these if they are not sure what to make:

- **DJ-friendly BPM tapper:** a huge tap area that fills the screen, shows
  the BPM with one decimal place, and a "half" and "double" button for
  tracks that feel twice as fast or slow.
- **Practice timer:** a fourth tab that counts practice minutes per day
  and plays a soft click when a session ends.
- **Setlist:** a list of songs with their tempos; tapping a song sets the
  metronome to it.
- **Speed trainer:** the metronome goes up by 2 BPM every 4 bars until a
  target tempo.
- **Tuner presets:** buttons for guitar, bass and violin strings that show
  which string is closest.
- **New colours:** their own colour theme, or a big flashing screen on
  beat one so they can see the beat on stage.
- **Different click sounds:** a wood block or hi-hat style click, made by
  changing `ClickSound` in the metronome maths file (run the tests after).

## 9. Common problems

| What they see | What to do |
|---|---|
| Xcode: "Signing for PocketStudio requires a development team" | Section 4.5 step 3: choose their Personal Team. |
| Xcode: "Failed to register bundle identifier" or "is not available" | The ID is taken. Change it (section 4.4) to something more personal. |
| iPhone: "Untrusted Developer" | Settings, General, VPN & Device Management, Trust. |
| iPhone: "Developer Mode disabled" or the phone is greyed out in Xcode | Turn on Developer Mode (section 4.5 step 4) and restart the phone. |
| Xcode: the iOS platform or simulator is "not installed" | Xcode, Settings, Components, then download the iOS platform. |
| The app stopped opening on the iPhone after a week | Free signing lasts 7 days. Connect the phone and click Play again. |
| Android Studio says the project needs a newer version of Android Studio or of the Android Gradle plugin | Their Android Studio is too old for this project. Update it: Help, Check for Updates (on a Mac: Android Studio menu, Check for Updates), or download the latest stable version from developer.android.com/studio. Do not change the project's version numbers to suit an old Android Studio. |
| Android Studio: "SDK location not found" | They opened the wrong folder. Open the `android` folder (section 5.2). Android Studio then fixes it by itself. |
| Android Studio: Gradle sync failed with a Java or JDK error | Settings, Build, Execution, Deployment, Build Tools, Gradle, and set Gradle JDK to the one bundled with Android Studio ("jbr"). |
| Android Studio: "Failed to find target" or missing platform | Click the "Install" link in the error, or open Tools, SDK Manager and install the platform it names. |
| The phone does not show up in Android Studio | Try another cable, tap Allow on the phone's USB debugging prompt, and on Windows install the phone maker's USB driver. |
| Tuner or meter shows nothing | The microphone permission was refused. Turn it on in the phone's Settings for Pocket Studio. On the simulator or emulator the microphone may not work at all. |
| No metronome sound on iPhone | Turn up the volume. The silent switch does not mute this app on purpose. |
| Android metronome stops with the screen off on some phones | Some brands stop background apps to save battery. In the phone's Settings, find Battery for Pocket Studio and choose "Unrestricted". |
| Red error lines after an AI change | Ask them to copy the first error message and paste it to you. Fix that one, then run again. |
