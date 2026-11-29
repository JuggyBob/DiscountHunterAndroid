# Discount Hunter 1.2.0

**Released 2026-11-29** · Android 7.0 (API 24)+ · Portrait

This release is about making the app yours and making what it tells you trustworthy. You can now
pick a pure-black AMOLED theme, one of fifteen bundled typefaces (including JetBrains Mono) and an
accent colour, with Settings reorganised into focused screens. Prices are now regional and **never
converted** — each one is shown in the currency the store actually quoted, or as **Price
unavailable** when the store did not quote one. Alerts, wishlist matching and the in-app installer
have all been made more reliable, with the security details tightened alongside.

## Highlights

- **AMOLED theme** alongside system / light / dark.
- **15 bundled fonts** — Inter (default), Manrope, Outfit, Plus Jakarta Sans, DM Sans, Poppins,
  Montserrat, Nunito Sans, Work Sans, Lato, Roboto, Roboto Slab, Merriweather, **JetBrains Mono**
  and IBM Plex Mono — each in Regular and Bold, licences viewable in About.
- **Accent colours**: default adaptive green, four presets and a custom picker with sliders and a
  hex field.
- **Redesigned Settings** subscreens — Appearance, User preferences, Data, Diagnostics, About and
  Support — with social links and a **Star on GitHub** card.
- **Redesigned 50/50 deal and wishlist rows**: artwork on the left, game data and actions on the
  right.
- **Region inferred from the device**, with no currency picker and no conversion. Prices are
  region-only, never converted, and a missing price reads **Price unavailable** rather than being
  invented.
- **Independent wishlist prices and per-game matching**, so a saved game cannot borrow another
  game's discount.
- **More reliable background alerts**, plain battery guidance, and per-channel notification checks.
- **Fixed the in-app update installer**, with a *Check on launch* option and a release-notes popup.

## Changelog

## [1.2.0] - 2026-11-29

A big appearance and trust release: make the app look yours, see honest regional prices, and rely on
more resilient alerts and updates.

### Added

- **An AMOLED theme.** A fourth option alongside system / light / dark — pure black surfaces for
  OLED screens.
- **Fifteen bundled fonts.** Inter (the default), Manrope, Outfit, Plus Jakarta Sans, DM Sans,
  Poppins, Montserrat, Nunito Sans, Work Sans, Lato, Roboto, Roboto Slab, Merriweather, JetBrains
  Mono and IBM Plex Mono. Each ships Regular and Bold weights with its licence text, viewable from
  About.
- **Accent colours.** A default savings green that adapts to light and dark, four presets (Ocean,
  Violet, Amber, Rose) and a custom picker with hue / saturation / value sliders and a hex field.
  The choice is saved, and the text colour on it is chosen by contrast ratio so it stays legible.
- **Settings split into focused subscreens.** Appearance, User preferences, Data, Diagnostics,
  About and Support, with social/subscription links and a **Star on GitHub** card in Support.
- **Redesigned deal and wishlist rows.** A true 50/50 split: artwork fills the left half and the
  game's data and actions the right, so store, price and discount are easier to scan.
- **Automatic update checks.** A *Check on launch* option, which only looks for a new release —
  nothing is downloaded without asking — and a release-notes popup on the update card.

### Changed

- **Prices are region-only and never converted.** The region is inferred from the device locale;
  there is no user currency picker. It selects which storefront is queried (US / DE / GB and the
  eurozone, with a US fallback for unknown regions) and never rewrites what a store answered. Every
  price is shown in the currency the store actually quoted — no ECB rate fetch, no `~` estimates,
  and never a borrowed symbol. Prices are never converted, and never shown for a region other than
  the one the device reports.
- **The lowest *known* price, with an honest gap.** A missing, `NaN` or negative amount reads
  **Price unavailable** instead of a fabricated figure, and such an offer never wins "Best": the
  cheapest offer with a known price per store does, with free games leading.
- **Wishlist prices are independent and matched per game.** Each saved entry is matched only
  against deals for that game, with store-aware matching, so one row can no longer borrow another
  game's discount. The store the game was saved from keeps its own live price; another store is used
  only when the saved one has no live offer.
- **Plainer battery guidance for background alerts.** When Android's battery optimisation is
  restricting checks, Settings says explicitly what to change, including "Don't optimize" /
  "Unrestricted" and, on some phones, Auto-start.

### Fixed

- **The in-app update installer could stall at the confirmation step.** Android blocks starting an
  activity from a background receiver, so the install confirmation is now delivered through a
  notification that the user can tap, and the outcome is persisted — the app can report what
  happened even though the update killed and replaced it.
- **A silenced notification channel swallowed a discovery.** Blocked channels are treated as
  undelivered, so a saved game's sale is still pending when the channel is re-enabled; the summary
  goes out on a channel that can actually post.
- **The in-app log's timestamp used a shared, mutable `SimpleDateFormat`** from the main thread,
  OkHttp IO, WorkManager IO and the crash handler at once. Immutable `DateTimeFormatter` instances
  now keep exported logs free of concurrent corruption.
- **`AppLog.minLevel` was advertised but ignored.** Lines below the configured priority are now
  dropped before they reach the ring buffer or logcat.

### Security

- **APK downloads are pinned to GitHub.** The initial URL and every redirect must be HTTPS on
  GitHub's own hosts, so a tampered release entry cannot point the download at an arbitrary server;
  the size declared in the release is capped as well.
- **The package-replacement receiver is not exported.** Only `BOOT_COMPLETED` needs an exported
  receiver; a separate, non-exported receiver handles `MY_PACKAGE_REPLACED`, so another app cannot
  spoof that broadcast and start work on the app's behalf.
- **User data stays off the cloud.** `allowBackup` is off and the backup/extraction rules exclude
  the DataStore (settings, wishlist, linked accounts and recent searches), alert records, snapshots
  and shared preferences.
- **Notification permission and channel state are checked before a discovery is recorded**, so a
  blocked permission or a silenced channel cannot mark an alert as delivered when nothing was
  posted.

## Install / upgrade

Download **`discount-hunter-1.2.0.apk`** from the **Assets** section of this release and tap it to
install.

- The APK is signed with the project's release key, so it installs **over** an earlier version —
  no uninstall is needed, and your wishlist, settings and price history are kept.
- If Android warns that the file is from an unknown source, allow your file manager to install
  apps in Settings, then go back and tap the APK again. That permission can be withdrawn
  afterwards under **Settings → Apps → (your file manager) → Install unknown apps → Deny**.

Requires **Android 7.0 (API 24)** or newer.

## Verification

Built from a clean checkout with **JDK 17** using
`./gradlew testDebugUnitTest lintDebug assembleRelease`: all **666 unit tests across 55 suites**
pass, lint reports no errors, and the release APK's **signature was verified** after the build.

## More

[README](https://github.com/JuggyBob/DiscountHunterAndroid#readme) ·
[Full changelog](https://github.com/JuggyBob/DiscountHunterAndroid/blob/main/CHANGELOG.md) ·
[All releases](https://github.com/JuggyBob/DiscountHunterAndroid/releases)
