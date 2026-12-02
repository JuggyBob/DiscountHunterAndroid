## Summary

<!-- Briefly describe what this PR changes and why. -->

## Related Issue

<!-- Link related issue(s), e.g., Fixes #123 (if applicable). -->

## Type of Change

- [ ] Bug fix (non-breaking change fixing an issue)
- [ ] New feature (non-breaking change adding functionality)
- [ ] UI / Accessibility / Theme improvement
- [ ] Documentation update
- [ ] Build / CI / Refactoring

## Verification Performed

List the commands and manual checks you ran locally:

- [ ] `./gradlew :app:testDebugUnitTest`
- [ ] `./gradlew :app:lintDebug`
- [ ] `./gradlew :app:assembleDebug`
- [ ] Manual verification on device/emulator (specify Android version & theme modes checked, e.g., Light / Dark / AMOLED)

## Checklist

- [ ] My changes follow the repository Kotlin/Compose conventions (`CONTRIBUTING.md`).
- [ ] Documentation (`README.md`, `CHANGELOG.md`) has been updated if user-facing behavior, permissions, or endpoints changed.
- [ ] Accessibility semantics (`contentDescription`, touch target sizes, contrast in Light/Dark/AMOLED) were reviewed for UI changes.
- [ ] I verified that no unintended data files, personal information, keystores (`*.jks`, `*.keystore`), `.env` secrets, or credentials were added.
