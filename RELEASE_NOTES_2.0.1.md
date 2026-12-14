# Discount Hunter 2.0.1

Discount Hunter 2.0.1 (14 December 2026) — a follow-up to 2.0.0, the completely
rewritten app. The rebuilt UI keeps everything the 1.x app promised — live Steam, Epic
Games Store and GOG deals in one feed — now with the blank-gap clipping fixed, correct
store counts and a proper fullscreen swipeable image viewer.

## Highlights

- **All-new UI**: onboarding with interactive theme/accent picker, a deals calendar strip
  (-7 to +21 days) over the combined Steam/Epic/GOG feed, and 50/50-style deal cards with
  honest prices.
- **Game details done right**: side-by-side store price comparison, swipeable in-app
  trailers (Media3 ExoPlayer), a fullscreen screenshot viewer, expandable PC requirements,
  and verified outbound store links.
- **Customization**: System/Light/Dark/AMOLED themes, 6 accent presets plus a custom HSV
  colour wheel, and 15 bundled fonts.
- **Wishlist & alerts**: Room-backed wishlist with cross-store tracking, plus optional
  periodic WorkManager deal alerts.
- **In-app updates**: check GitHub Releases on demand or automatically on launch, with a
  release-notes popup before installing.

## Fixed in 2.0.1

- UI clipping that left blank gaps on several screens of the rewritten UI is fixed.
- Per-store game counts shown in the app are corrected.
- The fullscreen screenshot viewer now supports swiping between images.

## Install / upgrade

Download `discount-hunter-2.0.1.apk` below. It uses the same package id
(`com.discounthunter.android`), namespace and signing key as the published 2.0.0
(the current latest release), so it installs over 2.0.0 without uninstalling first —
your wishlist and settings carry over. If Android warns about an unknown source,
allow your file manager to install apps; that is the only prompt Android shows.

## Verification

Built with Gradle 9.3.1 (Temurin JDK 25 locally; CI uses JDK 17) against
platform android-36.1 / build-tools 36.0.0:

```
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

- 31 unit tests across 4 suites — passing.
- Android Lint — clean.
- Signature verified with apksigner: `CN=Ivan Bizimoski`,
  SHA-256 `129281C504B52057CAAAA16AF180F4ECDA630FE74EF6700C77F15D21073D3DBD`.
- Package `com.discounthunter.android`, version 2.0.1 (versionCode 13), with
  namespace/applicationId and signing key identical to the published 2.0.0.

## More

- [README](README.md) — features, screenshots and building from source.
- [CHANGELOG](CHANGELOG.md) — full 2.0.1 entry and history.
- [All releases](https://github.com/JuggyBob/DiscountHunterAndroid/releases).