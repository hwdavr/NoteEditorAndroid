# AGENTS.md — Android
Platform index. Read the common `AGENTS.md` (mobile-harness-engineering root) first; this adds only Android specifics.

**Stack**: Kotlin · Jetpack Compose · Material 3 · Navigation Compose · Room · Hilt · KSP · Java 17 · minSdk 29 / targetSdk 34. Module: `app/`.

**Load**: L1 rule `ARCH`; UI work rule `SUI`; SEC triggers rule `SEC` (resolve IDs with the common `.agents/project-rules.yml`). This repo's `.agents/rules/` and `.agents/skills/` (`android-*`, `ui-verification`, `security-and-hardening`) hold the Android detail behind the common ones; `harness/scripts/` holds the Android gates.

**Concrete APIs**: secrets `local.properties` + `BuildConfig`; strings `stringResource()`; test IDs `testTag`; boundary tests via `run-android-instrumented-tests.sh`; approval needed for `@Suppress`, `@SuppressLint`, `tools:ignore`, ktlint/detekt disables, baselines.

## Commands — from this repo root
```bash
bash harness/scripts/check-full-source-rules.sh
./gradlew assembleDebug testDebugUnitTest ktlintCheck detekt
./gradlew :app:koverXmlReportDebug && bash harness/scripts/check-coverage.sh app/build/reports/kover/reportDebug.xml
ANDROID_SERIAL=<device> bash harness/scripts/run-android-instrumented-tests.sh --class <Class[#method]>
```

## Full UI test runs — only with approval
- Run a full UI suite only when there is a need, and only after the user approves that run.
- Run selected UI tests with that script and one `--class` each, not a hand-built Gradle or `adb` command. With
  approval, the full suite is the same script with `--all`.
- A change to both apps runs this suite at the same time as the iOS UI suite (separate devices), not one after the other.
