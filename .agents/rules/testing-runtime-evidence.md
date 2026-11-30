# Runtime Testing Evidence Rules — Android

Android mechanics for split rule `RUNTIME-EVIDENCE` (`.agents/project-rules.yml`, mobile-harness-engineering root): its common file owns the contract. Gates named here run from this app's root.

## Runtime Selection and Execution

- Prefer an emulator for instrumented UI tests; use a connected device only when none is present.
- `createComposeRule()` for isolated rendering/callback checks; `createAndroidComposeRule` or the
  production Activity/navigation graph when Activity, navigation, lifecycle, saved state, or
  post-return behavior is part of the claim.
- Stable semantics/test tags and real UI gestures; no `Thread.sleep` (use `waitUntil` / `waitForIdle`).
- Run instrumented tests through `harness/scripts/run-android-instrumented-tests.sh`, never Gradle
  connected tasks.

## IME Window Boundary

Primary evidence launches `createAndroidComposeRule<ProductionActivity>()` with its shipped manifest
configuration; never `setContent` over it. Tap the real input, wait for non-zero IME insets/visibility
(`WindowInsetsCompat`, root window insets), assert bounds in window coordinates against the keyboard top,
dismiss, and assert restoration. Record methods and runner XML in the `IME Production Boundary` table.

## UI Conformance Evidence

UI appearance is approved by a conformance review, never by a screenshot golden.

- **Review capture**: a JVM `*ReviewCaptureTest` under `app/src/test/java/<package>/roborazzi/` renders the
  production Composable at the Viewport via `@Config` qualifiers. Capture tests run only with
  `-Proborazzi.test.record=true`. Never resize a capture or an export to make them match.
- **Structural check**: a JVM semantics or instrumented test asserts required `testTag`s present,
  ordered, visible, unclipped, within tolerance.
- `recordRoborazziDebug`, `verifyRoborazziDebug`, `verifyAndRecordRoborazziDebug`, `captureToImage()`, and
  ADB screencaps are not acceptance evidence.

## Rendered Rich-Text Evidence

Assert the rendered node's `AnnotatedString` span styles through `SemanticsProperties.Text`, plus the
review capture; run `bash harness/scripts/check-rendered-output-contract.sh --platform android` for the named method.
