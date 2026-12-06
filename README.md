<div align="center">

# ShortsBlock

**Keep YouTube and Instagram. Lose Shorts and Reels.**

An Android app that removes the short-video feeds from YouTube and Instagram and leaves everything else working: search, subscriptions, long videos, DMs, Stories, posting.

Offline by construction · No account · No tracking · No paywall

[Download the latest APK](../../releases/latest) · [How it works](#how-it-works) · [Security model](#security-model)

</div>

---

## What it does

| | |
|---|---|
| **Hides the tab** | The Shorts tab and the Reels tab disappear from the bottom bar. They can't be seen or tapped. |
| **Closes the player** | If Shorts or Reels opens anyway (from a feed shelf, Explore, a notification, a link), ShortsBlock backs out immediately. |
| **Allows one, on your terms** | Optional, per app. A Reel a friend sends you in DMs plays. Swiping to the next one closes it. |
| **Pauses deliberately** | Pause for 5, 15 or 30 minutes with a press-and-hold, so it never happens on reflex. Resumes by itself. |

Every block is a separate switch, so you decide exactly how strict it is.

## Why it's different

Most apps in this category request internet access, ship analytics SDKs, and put the useful parts behind a subscription. ShortsBlock is built the other way around.

- **It cannot send data anywhere.** The app has no internet permission. That isn't a policy; Android itself refuses every connection it could try to make.
- **It only sees two apps.** The operating system filters events before they reach ShortsBlock. Your banking app, messages and browser are never delivered to it.
- **It narrows itself further at runtime.** Turn Instagram off and ShortsBlock stops receiving Instagram events entirely. Pause it and it receives nothing at all.
- **No third-party code.** Zero libraries beyond the Kotlin standard library. Everything that runs on your phone is in this repository.

## Install

1. On your Android phone, open the [latest release](../../releases/latest) and tap **ShortsBlock.apk**. Allow your browser to install apps when asked.
2. Open ShortsBlock and tap **Open Accessibility settings**, then turn on ShortsBlock.
3. If the switch is greyed out, Android is restricting an app installed from a file. Go to **Settings → Apps → ShortsBlock → ⋮ → Allow restricted settings**, then repeat step 2.

That's it. Open YouTube: the Shorts tab is gone.

> Upgrading from a build before 1.1? Uninstall the old version first. 1.1 introduced a permanent signing key, and Android won't replace an app signed with a different key.

Requires Android 8.0 or newer.

## Privacy, verified

The **Privacy** card inside the app reads these facts from the installed package at runtime. Nothing in it is a hard-coded claim.

| | |
|---|---|
| Network access | None. `INTERNET` is stripped from the manifest at build time. |
| Permissions requested | `VIBRATE`, for the optional haptic tap. Nothing else. |
| Apps it can read | YouTube and Instagram, enforced by the system-level package filter. |
| What it reads | Screen *structure* (view IDs, tab labels, sizes), held in memory for a few milliseconds and discarded. |
| Stored on device | Your switches and two counters. Excluded from cloud backup and device-to-device transfer. |
| Analytics, ads, crash reporting, accounts | None. |

To check the permissions yourself with a computer: `adb shell dumpsys package dev.ashwin.shortsblock | grep permission`

## Battery

ShortsBlock does nothing until YouTube or Instagram changes what's on screen, and even then it skips most of that work:

- Text-only updates (video timers, view counts, captions) are the bulk of all screen events during playback. They can't open a player or move a tab, so they're dropped before any work happens.
- Bursts of events are merged into a single check.
- The bottom-bar tab is found once, then re-validated with a single lightweight lookup instead of a full screen search.
- Everything stops when the screen turns off, when paused, and for any app you've switched off.

## How it works

ShortsBlock is an Android **Accessibility Service**, the same system interface screen readers use. It lets an app see the structure of what's on screen and press Back.

```
 YouTube / Instagram changes its screen
                 │
                 ▼
 Android delivers an event ── only for apps in scope, never others
                 │
                 ▼
 Text-only change? ── yes ──▶ ignored
                 │ no
                 ▼
 One merged check (~150 ms)
     ├─ Shorts/Reels tab in the bottom bar?  ──▶ cover it with an opaque, untappable box
     └─ Full-screen Shorts/Reels player?     ──▶ press Back (or, in "allow one" mode,
                                                   press Back only when you swipe on)
```

Safety rails:
- The cover is only ever drawn over a tab-sized area in the bottom 30% of the screen, and is removed within half a second of leaving the app.
- There's a cooldown between Back presses. If five presses in four seconds don't get out, it goes Home instead of looping.
- Players are matched by internal view ID *and* must fill most of the screen, so an inline preview or a cached player never triggers it.

## Security model

### On the phone

| Threat | Mitigation |
|---|---|
| The app leaks what it sees | No `INTERNET` permission. Enforced by the OS, verified at runtime in the app. |
| The app reads unrelated apps | System-level `packageNames` filter, narrowed further at runtime to enabled apps only. |
| Another app abuses the service | Only the system can bind it (`BIND_ACCESSIBILITY_SERVICE`). |
| Settings exfiltrated via backup or phone transfer | `allowBackup=false` plus explicit data-extraction rules for Android 12+. |
| Overlay intercepts your input | The tab cover is limited to the tab's bounds; the notice pill is non-touchable and non-focusable. |
| Malicious update | Android only accepts updates signed with the same key, which is never on the build machine. |

### In the build pipeline

Releases are built by GitHub Actions in two jobs on two separate machines.

| Job | Can do | Cannot do |
|---|---|---|
| **build** runs Gradle and its plugins | Read the source | Read the signing key, publish anything |
| **release** signs and publishes | Use the signing key, create a release | It runs no project code and no third-party actions, only Google's `apksigner` and GitHub's `gh` |

Also:
- The Gradle distribution is checked against its published SHA-256 before it runs.
- Source is fetched with plain `git`; the access token is never written to disk.
- The only third-party action (`actions/upload-artifact`) is pinned to a full commit SHA, and Dependabot proposes updates as reviewable pull requests.
- Every release lists the APK's SHA-256 and the signing certificate's fingerprint.

### Known residual risks

- **Accessibility access is powerful by nature.** Within YouTube and Instagram, the service *can* see on-screen text, including Instagram DMs. ShortsBlock only searches for specific view IDs and discards everything, and with no network it couldn't send anything if it tried. But the capability exists, which is why Android asks you to grant it explicitly.
- **Build dependencies aren't checksum-locked yet.** The Android Gradle Plugin and Kotlin compiler are downloaded over HTTPS from Google and Maven Central without per-artifact verification. They run only in the keyless build job. Gradle dependency verification is on the roadmap.
- **No independent audit.** The code is small enough to review yourself. `BlockerService.kt` is the only file that matters for privacy.

See [SECURITY.md](SECURITY.md) to report a vulnerability.

## Verifying a release

Each release page shows two fingerprints:
- **APK SHA-256** confirms the file you downloaded is the file CI produced.
- **Signing certificate SHA-256** is identical on every release. It's the key Android checks on every update.

## Settings

| Setting | Default | Effect |
|---|---|---|
| Block Shorts / Block Reels | On | Backs out of the full-screen player wherever it opens |
| Hide the Shorts tab / Reels tab | On | Covers the tab in the bottom bar |
| Allow one at a time | Off | The first Short or Reel plays; swiping to another closes it |
| Notice when blocked | On | A small pill at the top of the screen |
| Haptic tap | On | Follows your system touch-feedback setting |

## Troubleshooting

**The Accessibility switch is greyed out.** See step 3 of [Install](#install).

**A Short played for a split second.** Android doesn't let one app remove another app's screens; ShortsBlock backs out as soon as the player appears, typically within a fifth of a second.

**The tab cover is the wrong colour.** It follows your *system* light/dark setting. If you've forced YouTube or Instagram into a different theme, adjust `navColorLight` / `navColorDark` in `Targets.kt`.

**It stopped working after a YouTube or Instagram update.** The apps occasionally rename internal views. See [When an app update breaks detection](#when-an-app-update-breaks-detection).

**ShortsBlock was turned off on its own.** Some manufacturers' battery savers disable accessibility services. Exclude ShortsBlock from battery optimisation in system settings.

## Known limitations

- Shorts shelves inside the YouTube Home feed are still visible. Tapping one is blocked.
- In landscape and on tablets, YouTube moves its navigation to the side. The tab isn't covered there; the player block still works.
- Only the official apps are supported (`com.google.android.youtube`, `com.instagram.android`).

## For developers

```
app/src/main/java/dev/ashwin/shortsblock/
├── BlockerService.kt   The engine: scope narrowing, detection, actions
├── Targets.kt          Every app-specific view ID and label (edit this when apps change)
├── TabCover.kt         The overlay that hides a tab
├── BlockedNotice.kt    The "Shorts blocked" pill
├── Prefs.kt            Local settings and counters
└── ui/                 Activity and hand-drawn components (switch, hold button, rows)
```

Push to `main` and CI builds, signs and publishes a release. Changes to Markdown files alone don't trigger a build.

### When an app update breaks detection

Open the Shorts or Reels screen, **pause the video** (uiautomator can't capture a screen that's animating), then run:

```
adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -o 'resource-id="[^"]*"' | sort -u
```

Look for IDs containing `reel` (YouTube) or `clips` (Instagram), add them to `viewerIds` or `tabIds` in `Targets.kt`, and push.

## Roadmap

- Gradle dependency verification (`verification-metadata.xml`) for checksum-locked builds
- Covering YouTube's side navigation rail on tablets and in landscape
- Optional schedules (for example, strict during work hours)

---

ShortsBlock is an independent project and is not affiliated with Google, YouTube, Meta or Instagram. Names are used only to identify the apps it works with.
