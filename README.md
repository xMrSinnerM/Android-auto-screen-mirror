# Android Auto Screen Mirror

Mirror your Android phone's screen onto the Android Auto display in your car, with basic touch
control from the car screen back to the phone.

> ⚠️ **Parked use only.** Mirroring your phone to the car display is distracting and, in many
> places, illegal while driving. This app has no way to stop you from using it on the move. Only
> use it while the car is parked. You are responsible for using it safely and legally.

This is a sideload-only prototype. It is **not** eligible for the Google Play Store, because it
uses the navigation app category to draw arbitrary content. Android Auto only shows it after you
enable *Unknown sources* in Android Auto's developer settings.

## How it works

| Piece | What it does |
| --- | --- |
| `car/MirrorCarAppService` | Registers with Android Auto as a **navigation** app (AndroidX Car App Library). Navigation is the only category that gets a free drawing surface. |
| `car/MirrorScreen` | Shows a `NavigationTemplate`, so the whole map area is ours. Adds a Start/Stop button and a Pan button (for scroll gestures). |
| `car/CarSurfaceRenderer` | `SurfaceCallback` that draws each phone frame onto the car surface, letterboxed into the visible area. Maps car taps back to phone coordinates. |
| `capture/ScreenCaptureService` | Foreground service that holds the `MediaProjection` and mirrors the screen into a `VirtualDisplay` backed by an `ImageReader` (capped at 1280 px on the long side). Frames are passed as `HardwareBuffer`s, so there is no CPU copy. |
| `input/TouchInjectionService` | Optional `AccessibilityService` that injects taps and swipes coming from the car. It does not read screen content. |
| `MirrorHub` | In-process link between the phone side and the car side. |

Requirements: Android 10 (API 29) or newer on the phone, and Android Auto on the phone (or a
car/head unit that runs it).

## Install

**Prebuilt APK:** every push builds a debug APK and publishes it to a rolling prerelease. Open
the repo's **Releases** page, pick **Latest build (main)** (or the branch you want), and download
`screen-mirror-debug.apk`. Install it on the phone directly, or with:

```sh
adb install -r -i com.android.vending screen-mirror-debug.apk
```

**Build it yourself:** you need JDK 17 and the Android SDK (Android Studio is easiest).

```sh
./gradlew assembleDebug
adb install -r -i com.android.vending app/build/outputs/apk/debug/app-debug.apk
```

Use the **debug** build for now. Debug builds accept any Android Auto host (including the
Desktop Head Unit). Release builds only accept the hosts in the Car App Library's sample
allowlist.

## Phone setup

> **Important: install it so Android Auto thinks it came from Google Play.** Current Android Auto
> versions refuse to list Car App Library apps that were sideloaded normally (file manager, browser
> or plain `adb install`), even with *Unknown sources* turned on. Install it one of these ways:
>
> - **With a computer (adb):** uninstall any existing copy, then
>   ```sh
>   adb install -i com.android.vending screen-mirror-debug.apk
>   ```
>   `-i com.android.vending` records Google Play as the installer.
> - **Phone only:** use [UnknownAuto](https://github.com/GitMag/UnknownAuto) with Shizuku, which
>   does the same thing on the phone.

1. **Enable Android Auto developer mode.** Open Android Auto settings (Settings → Apps → Android
   Auto → *Additional settings in the app*, or Settings → Connected devices → Android Auto).
   Scroll to the bottom and tap **Version** about 10 times until it asks to enable developer
   settings, then confirm.
2. **Allow unknown sources.** In Android Auto settings, open the ⋮ menu → **Developer settings**
   and turn on **Unknown sources**. Without this, Android Auto hides sideloaded apps.
3. **(Optional) Enable car touch input.** Open Screen Mirror on the phone and tap
   *Enable car touch input*, then turn on **Screen Mirror touch input** in Accessibility settings.
   On Android 13+ a sideloaded app's accessibility toggle may be greyed out ("Restricted
   setting"). If so, go to Settings → Apps → Screen Mirror → ⋮ → **Allow restricted settings**,
   then try again.
4. If Screen Mirror does not show in the car's launcher: check it was installed with the Play
   installer mark (above), check Android Auto settings → **Customize launcher** and make sure it
   is ticked, then disconnect and reconnect the phone (or force-stop Android Auto) so it reloads
   its app list.

## Using it

1. Park the car. Connect the phone to Android Auto.
2. On the phone, open **Screen Mirror** and tap **Start mirroring**. Accept the safety notice the
   first time, then choose **Entire screen** in the capture dialog.
   (You can also tap *Start on phone* on the car display, which tries to open the app on the
   phone for you.)
3. On the car display, open **Screen Mirror** from the launcher. The phone screen appears,
   letterboxed to fit.
4. Tap on the car screen to tap on the phone. To scroll, press the **Pan** button (the
   four-arrow icon) and drag.
5. Stop with **Stop** on the car, the notification action, or the button in the phone app.

## Testing with the Desktop Head Unit (DHU)

The DHU emulates an Android Auto car screen on your computer.

1. In Android Studio, open **SDK Manager → SDK Tools** and install **Android Auto Desktop Head
   Unit Emulator**. It lands in `$ANDROID_HOME/extras/google/auto/`.
2. Do the phone setup above (developer mode and unknown sources).
3. In Android Auto's ⋮ menu, tap **Start head unit server**.
4. Connect the phone over USB and forward the port:
   ```sh
   adb forward tcp:5277 tcp:5277
   ```
5. Start the DHU:
   ```sh
   cd $ANDROID_HOME/extras/google/auto
   ./desktop-head-unit        # desktop-head-unit.exe on Windows
   ```
6. Open Screen Mirror in the DHU launcher and start mirroring from the phone. Clicking in the DHU
   window acts as a touch. Useful logs: `adb logcat -s ScreenCapture CarSurfaceRenderer`.

The DHU and the Car App Library have more options (other screen sizes, night mode, input
modes); see the official docs on testing with the DHU.

## Known limits

- **Not Play Store eligible.** Sideload plus *Unknown sources* only. Android Auto updates could
  change or block this at any time.
- **Hosts may limit apps.** Some cars or Android Auto versions may refuse or restrict
  non-allowlisted navigation apps, and a few OEM head units ignore *Unknown sources*.
- **Touch is basic.** Taps need car host API level 5 or newer. Scrolling works only in pan mode
  and is replayed as swipes from the last tapped point (or the screen centre), so it is
  approximate. There is no pinch, long-press, multi-touch, or keyboard input yet.
- **Frame rate and latency.** Expect noticeable lag. Capture is limited to 1280 px on the long
  side, and Android Auto re-encodes the car surface as video before sending it to the car.
- **Protected content is black.** Apps that set `FLAG_SECURE` (banking, many video apps with DRM)
  show as black, as with any screen recording.
- **Consent every time.** Android asks for screen-capture permission each session. On Android 14+
  the consent cannot be reused once mirroring stops.
- **Audio is not mirrored.** Audio already goes through Android Auto's normal media routing.
- **No driving lockout.** The app does not detect whether the car is moving. See the safety note
  above.

## Project layout

```
app/src/main/java/io/github/xmrsinnerm/screenmirror/
  MainActivity.kt              phone UI
  MirrorHub.kt                 phone <-> car link
  capture/ScreenCaptureService.kt
  car/MirrorCarAppService.kt   Car App entry point
  car/MirrorSession.kt
  car/MirrorScreen.kt
  car/CarSurfaceRenderer.kt
  input/InputForwarder.kt
  input/TouchInjectionService.kt
```

## Licence

No licence has been chosen yet. All rights reserved by the repository owner until one is added.
