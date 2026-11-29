# Discount Hunter

<p align="center">
  <img src="https://img.shields.io/badge/version-1.2.0-2ea44f?style=for-the-badge" alt="Version 1.2.0" />
  <a href="https://github.com/JuggyBob/DiscountHunterAndroid/releases/latest">
    <img src="https://img.shields.io/github/v/release/JuggyBob/DiscountHunterAndroid?label=Download&color=2ea44f&style=for-the-badge" alt="Latest release" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/License-Apache%202.0-D22128?style=for-the-badge" alt="Apache 2.0" />
</p>

**Every game discount from Steam, GOG and Epic in one Android feed — with an honest price, a wishlist
that stays in sync with the stores, and a rich detail page for every game.**

> [!NOTE]
> Version **1.2.0** makes the app yours: an AMOLED theme, 15 bundled fonts, accent colours, redesigned
> settings and rows, honest region-only prices, and more reliable background alerts. See
> [What's new in 1.2.0](#whats-new-in-120).

---

## Contents

- [What it does](#what-it-does)
- [What's new in 1.2.0](#whats-new-in-120)
- [Screenshots](#screenshots)
- [Download](#download)
- [Build from source](#build-from-source)
- [How it is built](#how-it-is-built)
- [Testing](#testing)
- [Reporting bugs](#reporting-bugs)
- [Contributing](#contributing)
- [License](#license)

---

## What it does

Discount Hunter is a native Android app (Kotlin + Jetpack Compose) that pulls live discounts from
**Steam, GOG and the Epic Games Store**, merges them into a single daily feed, and lets you save games
to watch their prices.

| | |
|---|---|
| 🛒 **Daily deal feed** | Every discount across all three stores, sorted and filterable, with a seven-day strip for browsing past and upcoming days |
| 🔎 **Cross-store search** | Search all three stores at once and get one deduplicated result per game, not one per store |
| 💶 **An honest price** | The storefront region is inferred from your device; prices are shown in the currency each store actually quoted. No currency picker, no invented conversions — a store with no usable price reads "Price unavailable" |
| ⭐ **Wishlist** | Save any game from the feed, search results or a detail page. Saved games rise to the top everywhere they appear, with their own live price |
| 🔔 **Deal alerts** | A notification when a saved game goes on sale, and when a game becomes free — with the name, the new price and the discount. Checked in the background, including when the app is closed |
| 🖼️ **Rich detail pages** | Hero art, screenshots, trailers, system requirements, genres, and "Where to buy" comparing every store that has the game |
| 📈 **Price history** | A chart of prices **this device** recorded, with deep links to external databases |
| 🎨 **Make it yours** | Material You, edge-to-edge, an AMOLED theme, 15 bundled fonts and accent colours |
| 🔄 **In-app updates** | Opt-in automatic check on launch with a release-notes popup, plus manual check, download and install from Settings |
| 🔒 **Private by design** | No account, no tracking, no analytics, no API keys. Everything is cached on-device |

---

## What's new in 1.2.0

### Make it yours — themes, fonts and accent colours

- **AMOLED theme.** A true pure-black theme for OLED screens, with a matching launch surface so the
  first frame is black too. It sits alongside Follow system, Light and Dark.
- **15 bundled fonts.** Inter, Manrope, Outfit, Plus Jakarta Sans, DM Sans, Poppins, Montserrat,
  Nunito Sans, Work Sans, Lato, Roboto, Roboto Slab, Merriweather, **JetBrains Mono** and IBM Plex
  Mono — available offline, each with its own licence shipped in the app.
- **Accent colours.** Pick from tuned defaults (Default green, Ocean, Violet, Amber, Rose) or open the
  custom picker for hue, saturation and an exact hex value, with a one-tap reset to the default.

<p align="center">
  <img src="docs/screenshots/11-appearance-customization.png" width="45%" alt="Appearance customization screen showing theme, font and accent colour options" />
</p>
<p align="center"><sub>Appearance — theme, font and accent colour</sub></p>

### Settings, reimagined

The old long scrolling page is now a set of focused subscreens:

| Subscreen | What it holds |
|---|---|
| **Appearance** | Theme, font and accent colour |
| **User preferences** | Included stores, deal feed and deal alerts |
| **Data** | Cache size, clearing cache and stored app data |
| **Diagnostics** | Export logs and the background-alert status with a **Check now** button |
| **About** | Installed vs latest version, release notes, legal and font licences |
| **Support** | Two YouTube cards — **JuggyBob** and **JuggyCode** — plus a **Star on GitHub** card |

### Rows that use the whole screen

- **Deal and Wishlist rows now use a true 50/50 split**: edge-to-edge 16:9 artwork fills the left half
  and a weighted text column fills the right, so titles, prices and store badges get room to breathe.

### Honest prices, without the guesswork

- **Region comes from your device.** The region used for store requests is inferred from the device
  locale — there is no region or currency picker.
- **No conversion.** Every price is shown in the currency the store actually quoted, with that
  currency's own symbol. No exchange-rate fetch, no `~` estimates, no borrowed symbol.
- **Honest lowest-price logic.** A missing, negative or unusable amount reads **Price unavailable**
  and never wins "Best". The cheapest offer with a known price per store wins; free leads; ties break
  on the store so the result is stable across screens.
- **Wishlist prices stand on their own.** A saved game's price is read live from its own store offer
  rather than borrowed from a feed row, so the wishlist, the feed and the detail page agree even when
  the stores disagree.

### More reliable alerts and updates

- **Background alerts you can trust.** The check runs on both a punctual, Doze-aware `AlarmManager`
  alarm and a reboot-safe `WorkManager` job, both idempotent so overlapping triggers cannot
  double-notify. Permission is asked for once after the intro, blocked checks are no longer recorded
  as delivered, free games are checked even with an empty wishlist, and diagnostics show the last and
  next check with a **Check now** button plus battery-optimisation and exact-alarm hints.
- **Update auto-check with a release-notes popup.** Opt in to check for a newer version on launch;
  when one is found, a popup shows the version and its release notes and offers install or dismiss.
  Nothing is downloaded without your say-so, and the installer is Android's own.

### Security hardening

- Download addresses from the release feed are treated as untrusted input: HTTPS only, restricted to
  GitHub hosts, with the guard installed on the network chain so redirects cannot escape it.
- Downloads are bounded by a hard byte cap, and release notes are rendered from a small Markdown
  subset with HTML stripped so a link in somebody's notes stays plain text.
- The public releases API is used without an embedded token, and store links are validated before
  being opened.

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/01-first-run-tour.png" width="30%" alt="First-run tour" />
  <img src="docs/screenshots/02-deals-feed.png" width="30%" alt="Deals feed" />
  <img src="docs/screenshots/03-search.png" width="30%" alt="Cross-store search" />
</p>
<p align="center"><sub>First-run tour &nbsp;·&nbsp; Deals feed &nbsp;·&nbsp; Cross-store search</sub></p>

<p align="center">
  <img src="docs/screenshots/04-detail-page.png" width="30%" alt="Game detail page" />
  <img src="docs/screenshots/05-detail-details.png" width="30%" alt="Game detail page with details" />
  <img src="docs/screenshots/06-wishlist.png" width="30%" alt="Wishlist" />
</p>
<p align="center"><sub>Game detail &nbsp;·&nbsp; Detail details &nbsp;·&nbsp; Wishlist</sub></p>

<p align="center">
  <img src="docs/screenshots/07-settings.png" width="30%" alt="Settings subscreens" />
  <img src="docs/screenshots/08-diagnostics.png" width="30%" alt="Diagnostics settings" />
  <img src="docs/screenshots/09-where-to-buy.png" width="30%" alt="Where to buy offers table" />
</p>
<p align="center"><sub>Settings &nbsp;·&nbsp; Diagnostics &nbsp;·&nbsp; Where to buy</sub></p>

<p align="center">
  <img src="docs/screenshots/10-about-whats-new.png" width="30%" alt="About and What's new dialog" />
  <img src="docs/screenshots/11-appearance-customization.png" width="30%" alt="Appearance customization" />
</p>
<p align="center"><sub>About / What's new &nbsp;·&nbsp; Appearance customization</sub></p>

---

## Download

<p align="center">
  <a href="https://github.com/JuggyBob/DiscountHunterAndroid/releases/latest">
    <img src="https://img.shields.io/github/v/release/JuggyBob/DiscountHunterAndroid?label=Download&color=2ea44f&style=for-the-badge" alt="Latest release" />
  </a>
</p>

**Grab it from the [Releases page](https://github.com/JuggyBob/DiscountHunterAndroid/releases/latest)
→ Assets.** That is the only place a phone can actually download it from — GitHub serves release
assets as real downloads, whereas a binary committed to a repository is fetched through the repo's
raw file path, which a phone browser will either refuse or save with the wrong name.

Every release contains:

- **`discount-hunter-<version>.apk`** — the optimised release build, signed with the release key
- **Source code (zip)** and **(tar.gz)** — generated by GitHub from the tagged commit

The APK is signed with the project's release key, so it installs **over** any earlier version
without an uninstall. If your device warns about an unknown source, allow your file manager to
install apps — that is the one prompt Android asks for:

1. Tap the downloaded `.apk`.
2. Android says it is from an unknown source → **Settings** → allow your file manager to install apps.
3. Go back and tap the APK again.

To withdraw that permission afterwards: **Settings → Apps → (your file manager) → Permissions →
Install unknown apps → Deny**.

Requires **Android 7.0 (API 24)** or newer. Portrait orientation only.

---

## Build from source

Discount Hunter is a standard Gradle project — no special tooling beyond the Android SDK.

**Requirements**

- **JDK 17+** (tested on JDK 25)
- Android SDK with platform **android-36.1** (API 36.1) and build-tools **36.0.0** installed
- The Gradle wrapper handles Gradle itself — nothing to install

**Quick start**

```bash
# Point the build at your SDK (or set ANDROID_HOME / ANDROID_SDK_ROOT)
echo "sdk.dir=<your Android SDK>" > local.properties

# Build a debug APK — no signing setup needed
./gradlew assembleDebug

# Run the unit tests, lint and build the optimised release APK
./gradlew testDebugUnitTest lintDebug assembleRelease
```

`assembleRelease` **hard-fails without release-signing credentials** rather than falling back to the
debug key. Provide them through a `keystore.properties` file in the project root (not committed) or
the equivalent `STORE_*` environment variables, documented in
[ENGINEERING.md — Release signing](docs/ENGINEERING.md#release-signing). No secret value is required
for debug builds.

The debug variant installs as `com.discounthunter.android.debug` so it sits alongside a release
install without one overwriting the other.

**Toolchain**

| | |
|---|---|
| Language | Kotlin 2.2.10 |
| UI | Jetpack Compose (BOM 2024.09.00), Material 3 |
| Gradle | 9.3.1 (via wrapper) |
| Android Gradle Plugin | 9.1.1 |
| Min / target SDK | 24 (Android 7.0) / 36 |
| JVM target | 11 |

---

## How it is built

```
app/src/main/java/com/discounthunter/android/
├── core/          # Pure Kotlin: models, text matching, price formatting
├── data/          # Networking, caching and parsing — one package per store
│   ├── steam/     # Steam Store API
│   ├── gog/       # GOG catalogue
│   ├── epic/      # Epic free-games feed (GraphQL)
│   ├── cache/     # Region-scoped snapshots, payload cache
│   └── repo/      # Repositories merging the stores together
├── alerts/        # Background deal alerts: detection, scheduling, notification
├── update/        # In-app updater: release metadata, download, install
├── diagnostics/   # In-app log + crash capture used by the export button
├── di/            # AppContainer — the hand-rolled dependency graph
└── ui/            # Compose screens, one package per screen, plus shared components
```

There is no dependency-injection framework and no database — DataStore for preferences, files for
the price-history snapshots, and a small hand-wired container for object lifetimes. The whole app is
around 110 Kotlin source files in `app/src/main`, with a matching test tree under `app/src/test`.

Some decisions worth knowing about, all explained at length in
[`docs/ENGINEERING.md`](docs/ENGINEERING.md) and [`DEV_NOTES.md`](DEV_NOTES.md):

- **Store-native ids, never titles.** A game is identified by its store id (`s1:1245620`) wherever
  one exists, and by a normalised title only as a fallback. Titles are never used as cache keys.
- **Prices are regional, never converted.** The device locale selects the storefront region; it does
  not convert amounts. Every price is shown in the currency the store itself quoted, never relabelled
  with a chosen symbol. A store that publishes no usable price reads "Price unavailable", and the
  cheapest offer with a known price is the one shown as "Best".
- **Media belongs to a verified identity.** A game's screenshots and trailers are only ever shown
  when the store positively confirmed the id, so one game can never display another's media.
- **The background check runs on two mechanisms.** An `AlarmManager` alarm is punctual and Doze-aware;
  a WorkManager periodic job is guaranteed and survives a reboot. Both end up running the same
  idempotent check, so overlapping triggers cannot double-notify. Only *changes* are announced — a
  game that is still discounted tomorrow is not announced again.

---

## Testing

```bash
./gradlew testDebugUnitTest      # 666 unit tests across 55 suites
./gradlew lintDebug              # Android lint
```

The suite covers the things that are easy to get quietly wrong: cross-store identity and media
ownership, price formatting and ranking (including unknown prices), cache invalidation and region
scoping, filtering and sorting, network failure and rate limiting, alert scheduling and notification
policies, in-app updates and download-host validation, and JSON/HTML parsing edge cases.

---

## Reporting bugs

Please read [`docs/ENGINEERING.md`](docs/ENGINEERING.md) — it explains how to file a useful report,
and the app has a built-in **Diagnostics → Export logs** button that attaches everything a maintainer
needs (the last few hundred log lines plus your device and memory info) to a bug report.

---

## Contributing

Pull requests are welcome. Coding standards and the reasoning behind the load-bearing decisions are
in [`docs/ENGINEERING.md`](docs/ENGINEERING.md) and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md),
and the full history of decisions in [`DEV_NOTES.md`](DEV_NOTES.md). By participating you agree to
license your work under the [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) license.

---

## License

[Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) — use it, change it, ship it.

This project is not affiliated with, endorsed by, or connected to Valve, GOG.com, or Epic Games.
Game titles, cover art and store data belong to their respective owners; the app displays them only
as returned by each store's public API.
