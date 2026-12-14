# Changelog

All notable changes to **Discount Hunter** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) when releases are tagged.

## [Unreleased]

## [2.0.1] - 2026-12-14

Follow-up to the rewritten 2.0.0 app: blank-gap UI clipping fixes, corrected per-store
game counts, and swipeable fullscreen images. Package id, namespace and signing key are
unchanged from 2.0.0, so this installs as a normal update and keeps 2.0.0 wishlist/settings data.

### Added

- Swipe navigation between images in the fullscreen screenshot viewer.
- Corrected the `User-Agent` version to `DiscountHunter-Android/2.0.1`.

### Changed

- Bumped `versionCode` to 13 and `versionName` to `2.0.1` (namespace and `applicationId` remain `com.discounthunter.android`, identical to the published 2.0.0 tag).

### Fixed

- Fixed UI clipping that left blank gaps on several screens of the rewritten UI.
- Corrected the per-store game counts shown in the app.

## [2.0.0] - 2026-12-02

### Added
- Multi-store PC game deal and giveaway discovery across **Steam**, **Epic Games Store**, and **GOG** using unauthenticated public storefront endpoints.
- First-launch animated 4-page onboarding flow (`OnboardingScreen`) with an interactive theme and accent color selector.
- Combined **Deals** feed with a scrollable `-7` to `+21` day calendar strip, store filters, `Free Only` toggle, in-feed search, sort options (`Recommended`, `Name (AÔÇôZ)`, `Price: High to Low`, `Price: Low to High`), and wishlist pinning.
- Local Room-backed **Wishlist** with cross-store offer tracking and undoable `Remove all`.
- Progressive cross-store **Search** ranked by title relevance (`SearchRelevanceRanker`).
- **Game Details** screen featuring cross-store price comparison with currency mismatch detection, description fallback (`Steam` ÔåÆ `Epic` ÔåÆ `GOG`), swipeable Media3 ExoPlayer video trailer carousel, fullscreen zoomable screenshot gallery, expandable system requirements, and validated outbound store links.
- **Appearance & Preferences**: `System`, `Light`, `Dark`, and `AMOLED` themes; 6 accent presets plus a custom HSV color wheel; 15 bundled Google Fonts; 8 storefront regions; optional offline `Sample Preview Mode` (`SAMPLE DATA` badged); WorkManager periodic deal alerts; live **Diagnostics** probes; **About**; and **Support** links.
- **GitHub Releases Update Checker (`Settings ÔåÆ About`)**: Manual **Check for updates** button, persisted **Check for updates on app start** toggle, release changelog pop-up (`UpdateAvailableDialog`) with **Install & Update** (opens the release APK download or release page in the browser), **Cancel**, and a per-version **Never show again** toggle targeting `JuggyBob/DiscountHunterAndroid`.
- GitHub release readiness documentation and automation: `README.md`, `LICENSE` (Apache 2.0), `NOTICE`, `CONTRIBUTING.md`, `SECURITY.md`, `RELEASE_CHECKLIST.md`, Gradle Wrapper (`9.3.1`), `.github/ISSUE_TEMPLATE/*`, `.github/PULL_REQUEST_TEMPLATE.md`, `.github/workflows/android-ci.yml`, and `.github/BRANCH_PROTECTION.md`.

### Changed
- Renamed the application and project metadata from `LootLedger` to **Discount Hunter** across launcher label, onboarding, Settings/About, notifications, diagnostics, User-Agent header, Gradle project name, and local storage identifiers (`discount_hunter_settings`, `discount_hunter_local.db`, `discount_hunter_deal_alerts`, `discount_hunter_deal_alert_history`).
- Restored Android `applicationId` to `com.discounthunter.android` (`versionCode = 12`, `versionName = "2.0.0"`) to preserve in-place upgrades from v1.2.0.
- Replaced the raster launcher icon with a geometric Vector Drawable adaptive icon (`ic_launcher_foreground.xml`, `ic_launcher_background.xml`), added an Android 13+ `<monochrome>` layer (`ic_launcher_monochrome.xml`), and regenerated density-specific rounded-square and circular fallback mipmaps.
- **Upgrade & Data Continuity:** `applicationId` remains `com.discounthunter.android`, so v1.2.0 receives an in-place install rather than a duplicate app. v2.0 is a complete rewrite with a new Room schema and different DataStore keys; v1.x wishlists, alert history and most settings do **not** migrate automatically. Users should export anything they need from v1.x before updating.

### Fixed
- Enabled Java 8+ core library desugaring (`desugar_jdk_libs`) in `app/build.gradle.kts` so `java.time` APIs pass Android Lint cleanly on `minSdk = 24`.
- Annotated `InAppTrailerPlayer` with `@androidx.annotation.OptIn(UnstableApi::class)` to resolve Media3 `PlayerView` `UnsafeOptInUsageError` lint errors.
