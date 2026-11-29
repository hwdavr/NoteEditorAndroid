# AGENTS.md — Android
Platform index. Read the common `AGENTS.md` (mobile-harness-engineering root) first; this adds only Android specifics.

**Stack**: Kotlin · Jetpack Compose · Material 3 · Navigation Compose · Room · Hilt · KSP · Java 17 · minSdk 24 / targetSdk 34. Module: `app/`.

**Load**: L1 `.agents/rules/android-architecture.md`; UI work `compose-rules.md`; SEC triggers `android-security.md`. This repo's `.agents/rules/` and `.agents/skills/` (`android-*`, `design-to-ui`, `ui-verification`, `security-and-hardening`) hold the Android detail behind the common ones; `harness/scripts/` holds the Android gates.

**Concrete APIs**: secrets `local.properties` + `BuildConfig`; strings `stringResource()`; test IDs `testTag`; boundary tests via `run-android-instrumented-tests.sh`; approval needed for `@Suppress`, `@SuppressLint`, `tools:ignore`, ktlint/detekt disables, baselines.

## Commands — from this repo root
```bash
bash harness/scripts/check-full-source-rules.sh
./gradlew assembleDebug testDebugUnitTest ktlintCheck detekt
./gradlew :app:koverXmlReportDebug && bash harness/scripts/check-coverage.sh app/build/reports/kover/reportDebug.xml
ANDROID_SERIAL=<device> bash harness/scripts/run-android-instrumented-tests.sh --all
```
