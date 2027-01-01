# AppPatcher

[![Build APK](https://github.com/Chungchuyen/AppPatcher/actions/workflows/build.yml/badge.svg)](https://github.com/Chungchuyen/AppPatcher/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/Chungchuyen/AppPatcher)](https://github.com/Chungchuyen/AppPatcher/releases/latest)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

A single LSPosed module that patches **Facebook, TikTok, Zalo, Messenger,
Google Photos and Gmail** — six modules covering seven packages — for ad
blocking, media downloading, privacy controls and many smaller tweaks.
The user interface is Vietnamese only.

> **Status:** actively developed and tested on the maintainer's device.
> Target apps update frequently, so individual hooks can break until the
> module is updated. See [Known issues](#known-issues-and-limitations).

## Overview

AppPatcher merges several existing open-source Xposed modules into one APK
with one settings app, keeping each upstream module's original hooking
mechanism rather than reimplementing it. It exists so the maintainer can
run one module instead of six, with a consistent interface and a single
update channel.

| Target app | Package(s) | Upstream module |
|---|---|---|
| Facebook | `com.facebook.katana` | [Loukious/FacebookAppAdsRemover](https://github.com/Loukious/FacebookAppAdsRemover) 1.27 |
| TikTok | `com.zhiliaoapp.musically`, `com.ss.android.ugc.trill` | [hik0w/TiktokPatchXposed](https://github.com/hik0w/TiktokPatchXposed) 4.5.0 |
| Zalo | `com.zing.zalo` | [amarinne/zalo-patch](https://github.com/amarinne/zalo-patch) 0.6.1 |
| Messenger | `com.facebook.orca` | FacebookGoodies (YMGPwcca), Messenger part only, for Messenger 584.1–591.1 |
| Google Photos | `com.google.android.apps.photos` | PixelMask (kinginu) |
| Gmail | `com.google.android.gm` | Gmail Hide Ads (MrxSiN) |

Upstream versions, merge notes and the upstream-check schedule are
recorded in [`UPSTREAM.md`](UPSTREAM.md).

## Features

- **Facebook** — blocks ads across Feed, Stories, Reels, Marketplace and
  games using the upstream DexKit discovery mechanism; video download
  button; account switching; encrypted session export/import
  (AES-256-GCM with a user password; legacy plain exports still import).
- **TikTok** — ad removal, video download, auto-scroll, burn-in
  protection overlay, playback position resume, region simulation
  controls (off by default). Settings open inside TikTok, as upstream,
  and existing TikTok settings are preserved.
- **Zalo** — the upstream Zalo Patch feature set: privacy and chat
  tweaks, call-recording controls, translation, notification ad
  filtering (needs notification-access permission), developer tools and
  diagnostics.
- **Messenger** — FacebookGoodies Messenger tweaks, including
  seen-receipt exceptions and a diagnostics screen.
- **Google Photos** — PixelMask feature spoofing.
- **Gmail** — hides ads in Gmail.

## How settings are applied

Each module reads its settings once when the target app's process starts;
there is no periodic polling. After changing a toggle, **force-stop the
target app and reopen it** (system Settings → Apps → target app → Force
stop, or the restart button in a module's settings where available).

- Facebook hooks, once installed, re-read toggles on each call (1-second
  snapshot cache), so turning a feature off mid-session works until the
  next restart; a hook is only installed if its toggle was on at startup.
- Most Zalo toggles need a Zalo restart; the translation group applies
  immediately.
- Messenger diagnostics are sent once at Messenger startup.
- TikTok AutoScroll, the burn-in overlay and ResumePosition use timers
  inherent to those features; they stop in the background or when off.
- No master switch: disable a module by unticking its LSPosed scope and
  rebooting (or force-stopping the target app).

## Compatibility

- Android 10 or newer (`minSdk 29`), arm64, root.
- LSPosed/Vector with libxposed API 102 support.
- Messenger features support Messenger **584.1–591.1** only; outside that
  range they disable themselves.
- Facebook/TikTok hooks are rediscovered on-device with DexKit after
  target updates. Zalo uses bundled symbol profiles plus on-device
  DexKit resolution, with an optional online catalog (below).

## Installation

1. Download the APK from the
   [latest release](https://github.com/Chungchuyen/AppPatcher/releases/latest)
   and install it.
2. Uninstall or disable the old standalone modules (Facebook App Ads
   Remover, TiktokPatchXposed, Zalo Patch).
3. In LSPosed, enable **AppPatcher** and tick the scopes you use:
   Facebook, TikTok (one or both packages), Zalo, Messenger, Google
   Photos, Gmail. Scope showing 6/7 is normal with one TikTok variant.
4. Reboot, or force-stop each target app and reopen it.
5. Open AppPatcher and tap an app to configure it. TikTok settings open
   inside TikTok.

Notes: TikTok settings are kept (stored in TikTok's data); Facebook/Zalo
settings from standalone modules do not migrate. On first Facebook launch
after install or a Facebook update, DexKit needs a few minutes to find
the ad-blocking points — leave Facebook open 3–5 minutes, then check
again. After updating AppPatcher, open it once, then restart Zalo. Zalo
notification ad filtering needs notification-access permission.

### Zalo symbol catalog

The Zalo module can fetch symbol profiles from the upstream author's
catalog server (`catalog.eza.dpdns.org`) and, on a catalog miss, upload
symbol evidence, as upstream does. Controlled by the **Automatic
compatibility catalog** toggle (AppPatcher → Zalo → Developer tools →
Compatibility catalog), on by default. Off keeps everything on-device;
hook locations are then resolved locally with DexKit, slower on first
launch after a Zalo update.

## Building

Pushing to `main` runs tests, builds the APK and publishes a release
([`.github/workflows/build.yml`](.github/workflows/build.yml)); pull
requests run tests and build checks but do not publish a release. To create
a pre-release build, open Actions → Build APK → Run workflow and select the
working branch; the APK is uploaded as a short-lived workflow artifact and
no GitHub Release is created. The release tag comes from `versionName` in
`app/build.gradle.kts`.

```shell
./gradlew assembleRelease
```

APK output: `app/build/outputs/apk/release/`. Release signing reads the
keystore from GitHub Actions Secrets (`KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); no signing key or
password is stored in this repository. A local release build needs those
environment variables and `app/keystore/apppatcher.p12`. Builds are
optimized for speed: the workflow skips the lint task, while release builds
enable R8 minification and resource shrinking; arm64 only, Gradle caching.

## Project structure

```text
app/src/main/java/   Module code, grouped by target app / upstream module
app/src/main/assets/ Bundled assets (DexKit notices, symbol profiles)
changelog/           Per-version release notes (Vietnamese)
.github/workflows/   CI build and release workflow
UPSTREAM.md          Upstream modules, merged versions, check schedule
RULES.md             Maintainer rules for this project
```

## Troubleshooting

- **Facebook ads still show** — leave Facebook open 3–5 minutes for the
  DexKit scan, restart Facebook, check the scope is ticked.
- **Toggle has no effect** — force-stop and reopen the target app.
- **Scope 6/7** — one TikTok variant installed; expected.
- **Zalo features missing after a Zalo update** — open AppPatcher once,
  restart Zalo; some features may stay off until an AppPatcher update.
- **Messenger features off** — check Messenger is within 584.1–591.1.

## Known issues and limitations

- The Zalo catalog check reports `module_too_old` because the catalog
  server compares AppPatcher's version code against the upstream
  module's minimum. Bundled profiles and on-device resolution are
  unaffected; downloading newer catalog profiles is unavailable until
  fixed.
- Hooks depend on target-app internals and can break on their updates,
  especially Zalo and Messenger.
- Interface is Vietnamese only.

## Uninstallation

Disable AppPatcher in LSPosed (or untick all scopes), reboot, uninstall
the APK. Target apps return to stock behavior; TikTok settings stored by
the module remain in TikTok's data until it is cleared.

## Changelog

Per-version notes in [`changelog/`](changelog/) and on the
[Releases](https://github.com/Chungchuyen/AppPatcher/releases) page.

## Credits

Merged upstream work is listed in [Overview](#overview); details in
[`UPSTREAM.md`](UPSTREAM.md). DexKit (LGPL-3.0) is bundled unmodified;
see `app/src/main/assets/dexkit-notices.txt`.

## Disclaimer

This module modifies third-party apps on a rooted device; use at your
own risk. Not affiliated with Meta, ByteDance, VNG, or Google.

## License

GPL-3.0 — see [`LICENSE`](LICENSE). Upstream components keep their own
licenses: `LICENSE-TIKTOK.txt`, `LICENSE-ZALO.txt` (MIT),
`LICENSE-FacebookGoodies.txt` (Apache-2.0), `LICENSE-PixelMask.txt`
(MIT), `LICENSE-GmailHideAds.txt` (GPL-3.0). The upstream Facebook
repository contains no license file.
