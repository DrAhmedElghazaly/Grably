# Contributing to Grably

Thanks for helping. Grably is download-only and deliberately
small — please keep changes in that spirit: no player/browser/gallery bloat,
no analytics, no yt-dlp/Python engine.

## Build

Requires JDK 21 and the Android SDK.

```bash
./gradlew :app:assembleRelease
```

Release signing uses the `RELEASE_*` environment variables
(see `.github/workflows/build.yml`); without them the APK is unsigned.

## Before a pull request

- Open an issue first for large changes or new site readers.
- Test on a real device or emulator with real links: paste/share, quality
  sheet, playlist, pause/resume, and both Arabic (RTL) and English.
- Screenshots of any UI change, dark mode, help a lot.
- Keep Arabic copy as the base; English is derived from it.

## Bug reports

Include an example link if possible, what you expected, what happened,
the Grably version, your device, and your Android version.

## Licence

By contributing you agree your contribution is licensed under GPL-3.0,
the same licence as the project (see `LICENSE` and `NOTICE`).
