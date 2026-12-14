# Release Checklist

Use this checklist before tagging and publishing a GitHub release of **Discount Hunter**.

## 1. Versioning & Application Identity

- [x] Confirm `applicationId` in `app/build.gradle.kts` is `com.discounthunter.android` (identical namespace/applicationId to the latest public release (2.0.0), so 2.0.1 installs as an update; the raw export's `discounterhunter` typo was corrected).
- [x] Increment `versionCode` to `13` and set `versionName` to `2.0.1` in `app/build.gradle.kts`.
- [ ] Verify `app_name` in `app/src/main/res/values/strings.xml`, `rootProject.name` in `settings.gradle.kts`, and `name` in `metadata.json` all say `Discount Hunter`.
- [ ] Verify `NetworkHelper` `User-Agent` version matches the release if updated.

## 2. Documentation & Legal

- [ ] Move relevant entries in `CHANGELOG.md` from `[Unreleased]` into a dated `[vX.Y.Z]` section (never invent retroactive releases).
- [ ] Verify `README.md` accurately reflects current features, endpoints, permissions, minimum SDK (`24`), and repository URLs.
- [x] Capture the 6 hero screenshots (`deals.png`, `wishlist.png`, `search.png`, `game-details.png`, `appearance.png`, `settings.png`) under `docs/screenshots/` and update the `README.md` screenshot table.
- [ ] Confirm `LICENSE` (Apache 2.0) and `NOTICE` (`Copyright 2026 JuggyBob`) are present and accurate.

## 3. Security, Privacy & Permissions Audit

- [ ] Inspect `app/src/main/AndroidManifest.xml` to ensure only required permissions are declared (`INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`).
- [ ] Confirm `POST_NOTIFICATIONS` is only requested at runtime when enabling Deal Alerts on Android 13+.
- [ ] Verify no real API keys, tokens, passwords, keystores (`*.jks`, `*.keystore`, `debug.keystore`), `.env` files, or personal emails are tracked in Git (`git status` / `git ls-files`).
- [ ] Verify `.env.example` contains only commented placeholder values.

## 4. Signing & Build Verification

- [ ] Confirm `android-ci.yml` passes on `main` (`:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`).
- [x] Run a clean local verification build on the release commit (2026-12-14 — `:app:testDebugUnitTest` (31 tests) and `:app:lintDebug` passed; signed `:app:assembleRelease` verified):
  - `./gradlew :app:testDebugUnitTest`
  - `./gradlew :app:lintDebug`
  - `./gradlew :app:assembleRelease` (or `:app:bundleRelease` for Play Store) using release signing environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) stored outside the repository.
- [ ] Smoke-test the release APK on a physical device or emulator across:
  - Onboarding flow (first launch + theme/accent picker)
  - Deals calendar + store filters + sort + in-feed search
  - Search + Wishlist add/remove/undo
  - Game Details (prices, fallback description, trailer swipe playback, fullscreen screenshots, outbound store link)
  - Settings (Light/Dark/AMOLED themes, fonts, region change, Sample Preview Mode, Diagnostics)

## 5. GitHub Repository & Release Publication

- [ ] Confirm branch protection rules on `main` are enabled remotely (see `.github/BRANCH_PROTECTION.md`) and Private Vulnerability Reporting is enabled under GitHub Security settings.
- [ ] Create and push an annotated tag (e.g., `git tag -a v1.0.0 -m "Discount Hunter v1.0.0"`).
- [ ] Draft the GitHub Release from the tag, summarizing highlights from `CHANGELOG.md` and calling out any upgrade/data-migration notes (`com.discounterhunter.android` package ID change).
- [ ] Attach the signed release APK (if distributing directly) and SHA-256 checksums.
