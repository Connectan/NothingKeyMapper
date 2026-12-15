<p align="center"><img src="docs/icon.svg" width="96" alt="icon"></p>

# Nothing Key & Shutter

[日本語](README.md) | **English**

![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![Version](https://img.shields.io/badge/version-1.2-brightgreen)
![Made with](https://img.shields.io/badge/Jetpack%20Compose-Kotlin-7F52FF?logo=kotlin&logoColor=white)

**An Android app that remaps the Essential Key, the Glyph Matrix button and other hardware buttons on a Nothing Phone, and silences the forced camera shutter sound on Japanese-region devices.**

> Unofficial. Not affiliated with Nothing Technology Limited.

---

## Features

### Button remapping
- Register the Essential Key, the Glyph Matrix button (on the back), volume keys and other hardware buttons by pressing them.
- Assign a different action to **single tap, double tap and long press**.
- Available actions:
  - **Launch any installed app**
  - **Take a photo** (opens the camera and shoots after about 2 s, or shoots immediately if it is already open)
  - **Record video** (start / stop)
  - Screenshot, flashlight toggle, lock screen, ringer mode cycle
  - Play/pause, next track, previous track
  - Home, back, recents, notification shade, quick settings

### Fully disable the stock Essential Key behavior
While an action is assigned to the Essential Key, its original functions (screenshot capture, Essential Space, Essential recorder, voice actions) are turned off.

- Deleting the mapping, switching it off, or clearing all of its actions **restores everything automatically**.
- The original setting values are saved before any change and put back on restore.
- A button with no action assigned is passed through untouched.

### Also disables the stock Glyph Matrix button behavior
While an action is assigned to the Glyph Matrix button (scan code `251`), Glyph Toys and the haptic feedback on press are turned off. Like the Essential Key, deleting or switching off the mapping restores the original setting.

### Forced shutter sound mute
On devices sold in Japan the shutter sound plays even in silent mode. This app mutes only that forced sound (`AUDIO_STREAM_ENFORCED_AUDIBLE`).

- Ringtone, media, alarm and other volumes are not touched.
- Video start/stop sounds are muted as well.
- The mute is re-applied automatically when the ringer mode changes or headphones are plugged in or out.

---

## Requirements

- Tested on a **Nothing Phone (3)** only. Other models are untested (scan code `250` for the Essential Key and `251` for the Glyph Matrix button are hard-coded).
- Android 10 or later
- **Accessibility service** (used to detect key presses)
- **[Shizuku](https://shizuku.rikka.app/)** (used to disable the stock Essential Key behavior, mute the shutter, take photos/videos and change the ringer mode)

Launching apps, screenshots, flashlight, media controls and Home/Back work without Shizuku.

---

## Usage

1. Install and start [Shizuku](https://shizuku.rikka.app/) (it can be started with wireless debugging).
2. Open this app and enable the **accessibility service**.
3. Tap "grant" in the **Shizuku** row.
4. Tap **+** and press the button you want to register.
5. Tap the single tap / double tap / long press rows and pick an action.
6. Turn on "Shutter sound force mute" if you want a silent shutter.

### ⚠️ Notes
- **Restart Shizuku after every reboot.** The shutter mute does not work until it is running (the Essential Key disable survives reboots).
- **Remove the Essential Key / Glyph Matrix mappings and turn the mute off before uninstalling.** Otherwise the stock features stay disabled.
- While the Essential Key is assigned, the Essential Space app itself is unavailable.
- Key input and shooting with the screen off or on the lock screen are not supported.
- Muting while headphones or Bluetooth are connected is untested.
- Disabling the stock Glyph Matrix button behavior works by switching a system setting. Verification on the Nothing Phone (3) is still in progress, so it may not be fully effective.
- Use at your own risk.

---

## How it works

| Feature | Method |
|---|---|
| Key detection | Accessibility service `onKeyEvent` (`FLAG_REQUEST_FILTER_KEY_EVENTS`). The Essential Key has no key code, so it is matched by scan code |
| Disabling stock Essential Key behavior | Via Shizuku: `pm disable-user` on `com.nothing.ntessentialspace` / `com.nothing.ntessentialrecorder`, and the `nt_essential_voice_action_*` settings set to 0. Restored with `pm enable` and the saved values |
| Disabling stock Glyph Matrix behavior | Via Shizuku: `settings put system led_effect_glyph_toys_enable 0`. On restore the saved value is put back (or the key is deleted if it was unset) |
| Shutter mute | Via Shizuku: `cmd audio adj-group-volume <enforced-audible group> UNMUTE → MUTE`. Plain `setStreamVolume` is overridden by the forced camera sound setting (`config_camera_sound_forced`) |
| Shooting | `am start` (`STILL_IMAGE_CAMERA` / `VIDEO_CAMERA`, clearing the task) and `input keyevent KEYCODE_CAMERA` |

---

## Build

```bash
./gradlew :app:assembleDebug
```

Requires JDK 17 and the Android SDK (compileSdk 35). Put `sdk.dir=...` in `local.properties`.
The APK is written to `app/build/outputs/apk/debug/`.

Package name: `com.connectan.nothingkeymapper`.
