# Branch Protection Guide (`main`)

> **Status: Instructions Only (Not Active Yet)**  
> This repository was prepared locally without remote GitHub API access. These rules are **not** enforced until you apply them in your GitHub repository settings after pushing.

---

## Recommended Branch Protection Settings for `main`

In your GitHub repository, navigate to **Settings → Branches → Add branch protection rule** (or **Settings → Rules → Rulesets → New branch ruleset**), target `main`, and enable:

1. **Require a pull request before merging**
   - Require at least **1** approval before merging (if working solo, keep PR requirement enabled for audit history or configure according to your maintainer workflow).
   - Enable **Dismiss stale pull request approvals when new commits are pushed**.
2. **Require status checks to pass before merging**
   - Enable **Require branches to be up to date before merging**.
   - Select the required check from `.github/workflows/android-ci.yml`:
     - **`Build, Lint, and Unit Tests`**
3. **Require conversation resolution before merging**
   - Ensures all review comments are addressed before merge.
4. **Block destructive history changes**
   - Do **not** enable **Allow force pushes**.
   - Do **not** enable **Allow deletions**.
5. **Apply to administrators** *(recommended)*
   - Enable **Do not allow bypassing the above settings** so `main` stays protected consistently.

---

## Additional Recommended Security Settings

- **Settings → Code security → Private vulnerability reporting**: Enable this so contributors can report security issues privately as documented in [`SECURITY.md`](../SECURITY.md).
- **Settings → Code security → Dependabot alerts**: Recommended for monitoring Gradle and GitHub Actions dependency advisories.

---

## CI Scope Note

The `Android CI` workflow runs JVM unit/Robolectric tests (`:app:testDebugUnitTest`), Android Lint (`:app:lintDebug`), and the debug APK build (`:app:assembleDebug`). It does **not** run instrumented emulator tests (`:app:connectedDebugAndroidTest`, which currently contains only the template `ExampleInstrumentedTest`) and does **not** publish releases or store builds.
