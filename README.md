# ShortsBlock

Removes **YouTube Shorts** and **Instagram Reels** on Android while keeping the rest of both apps.

- **Hide tab:** covers the Shorts / Reels bottom-nav tab, so it can't be seen or tapped.
- **Block player:** if the full-screen Shorts/Reels player opens from anywhere (feed shelf, Explore, a link), it presses Back.
- **Allow a single one** (optional, per app): a Short or Reel someone sends you plays, but swiping to the next one kicks you out.
- **Pause 10 min:** temporarily turns blocking off.

## Privacy

- **No `INTERNET` permission.** The manifest explicitly removes it, so Android blocks all network access at the OS level.
- **Zero third-party dependencies:** no analytics, ads, Firebase, or AndroidX. Only Kotlin stdlib.
- **Scoped to two apps:** `packageNames` in `accessibility_service_config.xml` means the system only sends events from YouTube and Instagram.
- **Nothing read is stored.** Screen structure is inspected in memory. The only things saved are your toggles and a block counter.
- `allowBackup=false`.

To verify on the device (after installing):

```
adb shell dumpsys package dev.ashwin.shortsblock | grep -i permission
```

`android.permission.INTERNET` must not appear.

## Build & install (Mac)

1. Install Android Studio. Open this folder. Let Gradle sync (Android Studio downloads Gradle automatically).
2. **Test device:** an Android phone with USB debugging on, *or* Device Manager → a Pixel image **with Google Play** (ARM64 runs natively on Apple Silicon) → install YouTube + Instagram from the Play Store.
3. Press **Run ▶**.
   For an APK file: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
4. Open ShortsBlock → **Open Accessibility settings** → ShortsBlock → On.
   - If the toggle is greyed out (common when installed from an APK file): **App info → ⋮ → Allow restricted settings**, then retry. Installs via Android Studio over USB usually skip this.

## How it works

`BlockerService` (an `AccessibilityService`) receives window/content/scroll events from the two apps and coalesces them (~120 ms):

1. Searches the active window for the tab (view id first, then exact `"Shorts"`/`"Reels"` text in the bottom 30% of the screen) and places a `TYPE_ACCESSIBILITY_OVERLAY` box over it.
2. Looks for the player by view id and requires it to be visible and ≥60% of the screen.
   - Block mode → `GLOBAL_ACTION_BACK`.
   - Allow-one mode → records the pager's item index; when a full-height scroll event reports a different index → Back.
3. Safety: 700 ms cooldown between Backs. If 5 Backs within 4 s don't exit, it goes Home instead of looping. A watchdog removes the overlay as soon as you leave the app.

All app-specific ids live in `Targets.kt`.

## When it stops working

YouTube/Instagram rename internal view ids occasionally. To find the new ones, open the Shorts/Reels screen (**pause the video**, since uiautomator can't dump while a video animates), then run:

```
{ ~/Library/Android/sdk/platform-tools/adb shell uiautomator dump /sdcard/ui.xml && ~/Library/Android/sdk/platform-tools/adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -o 'resource-id="[^"]*"' | sort -u; } 2>&1 | tee /dev/tty | pbcopy
```

Look for ids containing `reel` (YouTube) or `clips` (Instagram), add them to `viewerIds` / `tabIds` in `Targets.kt`, and rebuild.

## Known limitations

- Android doesn't let one app delete another app's UI. The tab is *covered*, and the player is *exited*, so you may see a Short for ~0.2 s before Back fires.
- Shorts shelves inside the YouTube Home feed are still visible. Tapping one is blocked.
- The tab cover's colour follows the **system** dark/light mode. If you force YouTube/Instagram into a different theme than the system, change `navColorLight`/`navColorDark` in `Targets.kt`.
- In landscape or on tablets YouTube moves its nav to the side. The tab isn't covered there, but the player block still works.
- Only the official apps are covered (`com.google.android.youtube`, `com.instagram.android`). Add other packages in both `Targets.kt` and `accessibility_service_config.xml`.
