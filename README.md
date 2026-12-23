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
| `render/SurfaceFrameDrawer` | Draws frames onto any surface, letterboxed, and maps taps back to phone coordinates. Shared by both car routes. |
| `parked/CarDisplayActivity` (parked flavor) | Activity shown on the car display as a parked app (Android 15+). |
| `car/MirrorCarAppService` | Registers with Android Auto as a **navigation** app (AndroidX Car App Library). Navigation is the only category that gets a free drawing surface. |
| `car/MirrorScreen` | Shows a `NavigationTemplate`, so the whole map area is ours. Adds a Start/Stop button and a Pan button (for scroll gestures). |
| `car/CarSurfaceRenderer` | `SurfaceCallback` that draws each phone frame onto the car surface, letterboxed into the visible area. Maps car taps back to phone coordinates. |
| `capture/ScreenCaptureService` | Foreground service that holds the `MediaProjection` and mirrors the screen into a `VirtualDisplay` backed by an `ImageReader` (capped at 1280 px on the long side). Frames are passed as `HardwareBuffer`s, so there is no CPU copy. |
| `input/TouchInjectionService` | Optional `AccessibilityService` that injects taps and swipes coming from the car. It does not read screen content. |
| `MirrorHub` | In-process link between the phone side and the car side. |

Requirements: Android 10 (API 29) or newer on the phone, and Android Auto on the phone (or a
car/head unit that runs it).

## Install

**Prebuilt APK:** every push builds debug APKs and publishes them to a rolling prerelease. Open
the repo's **Releases** page, pick **Latest build (main)** (or the branch you want), and download
`screen-mirror-debug.apk` (full) or `screen-mirror-lite-debug.apk` (lite). See *Phone setup* for
how to install it so Android Auto lists it. With adb:

```sh
adb install -r -i com.android.vending screen-mirror-debug.apk
```

**Build it yourself:** you need JDK 17 and the Android SDK (Android Studio is easiest).

```sh
./gradlew assembleFullDebug   # or assembleLiteDebug / assembleParkedDebug
adb install -r -i com.android.vending app/build/outputs/apk/full/debug/app-full-debug.apk
```

Use the **debug** build for now. Debug builds accept any Android Auto host (including the
Desktop Head Unit). Release builds only accept the hosts in the Car App Library's sample
allowlist.

## Phone setup

### Which APK?

| APK | Car touch control | Notes |
| --- | --- | --- |
| `screen-mirror-debug.apk` (full) | Yes | Declares an accessibility service. In some countries Play Protect blocks installing it from a browser or file manager ("App blocked to protect your device"). |
| `screen-mirror-lite-debug.apk` (lite) | No, use the phone to tap | No accessibility service, so that Play Protect block does not apply. |
| `screen-mirror-parked-debug.apk` (parked) | No, use the phone to tap | **Easiest, phone only.** Android 15+ only. Shows up in Android Auto as a parked app after a normal install, no Play installer mark needed. Only works while parked. |

### Parked APK (Android 15+, phone only)

This version doesn't use the Car App Library. It is an ordinary activity that Android Auto shows on
the car display as a *parked app* (`CAR_LAUNCHER`, see
[Google's parked-app docs](https://developer.android.com/training/cars/parked/auto)). Other
sideloaded parked apps show up after a plain install with *Unknown sources* turned on, so it skips
the Shizuku/adb step below.

1. Download `screen-mirror-parked-debug.apk` on the phone and open it to install (allow your
   browser or file manager to install unknown apps). Uninstall other Screen Mirror versions first.
2. Turn on Android Auto developer mode and **Unknown sources** (see *Android Auto settings* below).
3. Reconnect to the car. Open **Screen Mirror** from the car's launcher, tap **Start mirroring**,
   and choose to share the entire screen. If the capture prompt shows on the phone, accept it there.
4. Android Auto hides or pauses parked apps when the car moves.

### Install so Android Auto lists it

Current Android Auto versions refuse to list Car App Library apps unless Android records **Google
Play as the installer**, even with *Unknown sources* turned on. A normal install from a browser or
file manager doesn't set that, and an app can't set it for itself. Two ways to do it:

**Phone only (Android 11+, needs Wi-Fi, no computer):**
1. Install **Shizuku** from Google Play.
2. Turn on Developer options (Settings → About phone → tap *Build number* 7 times).
3. In Shizuku, choose *Start via Wireless debugging* → *Pairing*, open Settings → Developer options
   → Wireless debugging → *Pair device with pairing code*, and type the code into Shizuku's
   notification. Then tap *Start* in Shizuku.
4. Install [UnknownAuto](https://github.com/GitMag/UnknownAuto/releases) (allow it to install
   unknown apps), tap *Load APK*, pick the Screen Mirror APK, and tap *Install*. Allow Shizuku
   when asked.
5. Uninstall any earlier Screen Mirror first, or the install fails.

After a reboot Shizuku stops; you only need it again to install an update.

**With a computer (adb):** uninstall any existing copy, then
```sh
adb install -i com.android.vending screen-mirror-debug.apk
```

### Android Auto settings

1. **Enable Android Auto developer mode.** Open Android Auto settings (Settings → Apps → Android
   Auto → *Additional settings in the app*, or Settings → Connected devices → Android Auto).
   Scroll to the bottom and tap **Version** about 10 times until it asks to enable developer
   settings, then confirm.
2. **Allow unknown sources.** In Android Auto settings, open the ⋮ menu → **Developer settings**
   and turn on **Unknown sources**. Without this, Android Auto hides sideloaded apps.
3. **(Optional, full APK only) Enable car touch input.** Open Screen Mirror on the phone and tap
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
