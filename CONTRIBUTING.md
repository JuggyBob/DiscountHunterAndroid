# Contributing to Discount Hunter

Thank you for your interest in contributing to **Discount Hunter**! Please read these guidelines before opening an issue or submitting a pull request.

---

## Reporting Bugs & Suggesting Features

- **Bug Reports:** Use the [Bug Report template](.github/ISSUE_TEMPLATE/bug_report.yml). Include your app version, Android version/device model, clear reproduction steps, expected vs. actual behavior, and redacted logs/screenshots (never include API keys, keystores, or personal data).
- **Feature Requests:** Use the [Feature Request template](.github/ISSUE_TEMPLATE/feature_request.yml) and describe the problem, proposed change, and expected user benefit.
- **Security Issues:** **Do not** open a public issue for security vulnerabilities. Follow [SECURITY.md](SECURITY.md) instead.

---

## Development Workflow & Branch Naming

1. Fork the repository and create a branch from `main` using one of these prefixes:
   - `feature/<short-topic>` — new user-facing features or enhancements
   - `fix/<short-topic>` — bug fixes
   - `docs/<short-topic>` — documentation, README, or template updates
2. Keep pull requests focused on a single logical change so they are easy to review.
3. Never commit personal data, real API keys, `.env`, `local.properties`, `*.keystore`, or `*.jks` files.

---

## Project Architecture & Conventions

Discount Hunter follows a layered MVVM architecture written in **Kotlin** and **Jetpack Compose**:

- **`com.example.data.remote.*`**: Storefront clients (`steam`, `epic`, `gog`), `NetworkHelper`, and `SampleCatalogProvider`. Keep store parsing defensive against missing/null fields and clearly separate sample data (`isSampleData = true`) from live store offers.
- **`com.example.data.local` & `com.example.data.repository`**: Room entities/DAOs (`AppDatabase`), DataStore preferences (`UserSettingsRepository`), and repositories.
- **`com.example.domain.*`**: Pure Kotlin domain models (`Models.kt`) and deterministic business logic (`DealSorter`, `GameMatcher`, `PriceComparator`, `DescriptionFormatter`, `SearchRelevanceRanker`, `StoreUrlValidator`, `SystemRequirementsParser`, `DealNotificationEvaluator`).
- **`com.example.di`**: Lightweight manual constructor injection via `AppContainer` (avoid introducing heavy DI frameworks unless discussed first).
- **`com.example.ui.*`**: Material 3 Jetpack Compose screens, components, ViewModels (`StateFlow` + `collectAsStateWithLifecycle`), and theme tokens.

### Coding Standards

- Follow official Kotlin formatting (`kotlin.code.style=official` in `gradle.properties`) with 2-space indentation matching the existing codebase.
- Use `MaterialTheme.colorScheme` and shared border/theme helpers (`appCardBorder`, `LocalIsAmoled`, `LocalStorePalette`) instead of hardcoding hex colors inside Composables.
- Keep user-facing strings in `app/src/main/res/values/strings.xml` where appropriate, provide meaningful `contentDescription` values for icons/images, maintain `>= 48.dp` touch targets, and attach `Modifier.testTag(...)` to primary interactive controls.
- Do not modify `signingConfigs` or `buildTypes.*.signingConfig` in `app/build.gradle.kts`, and never modify `debug.keystore.base64`.
- Do not add unnecessary Android permissions or hardcode credentials.

---

## Required Local Checks

Before submitting a pull request, ensure you have a local `debug.keystore` (see [README.md](README.md#2-generate-a-local-debug-keystore-first-time-setup)) and run all checks locally:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

All unit/Robolectric tests and Android Lint checks must pass without errors.

---

## Pull Request Checklist

When opening a PR, fill out [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md) and confirm:

- [ ] Code compiles cleanly and matches repository Kotlin/Compose conventions.
- [ ] `:app:testDebugUnitTest`, `:app:lintDebug`, and `:app:assembleDebug` pass locally.
- [ ] Documentation (`README.md`, `CHANGELOG.md`, comments) is updated if behavior, endpoints, permissions, or settings changed.
- [ ] Accessibility semantics (`contentDescription`, touch targets, Light/Dark/AMOLED contrast) were checked for UI changes.
- [ ] No secrets, keystores, personal data, or unrelated build artifacts were committed.
