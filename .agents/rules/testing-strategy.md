---
trigger: always_on
---

# Testing Strategy Rules — Android

Android mechanics for split rule `TEST` (`.agents/project-rules.yml`, mobile-harness-engineering root): its common file owns the contract: execution intent, layer selection, coverage thresholds, feature and
bug policy, evidence invariants, and shared JSON scenarios. Read it first; this file adds only where
and how those layers run on Android. Gates named here run from this app's root.

## Test layers

| Common layer | Android layer | Location | Framework and naming |
|---|---|---|---|
| Unit | Unit tests (JVM) | `app/src/test/` | ViewModel tests inherit from `BaseViewModelTest`; class names end with `Test.kt` |
| Integration | Integration tests (JVM) | `app/src/test/` | ViewModel integration tests inherit from `BaseViewModelIntegrationTest`; class names end with `IntegrationTest.kt` |
| Integration across the real app process | Instrumented loopback boundary | `app/src/androidTest/` | Launch the shipped app and exercise the shipped Retrofit/OkHttp transport against the loopback HTTP server |
| On-device UI | Instrumented tests | `app/src/androidTest/` | Compose rendering, gestures, navigation, lifecycle, Android SDK behavior |

"Off-device" in the common rule means the JVM on Android. Do not create AndroidJUnit/`androidTest`
classes merely to execute an ephemeral `exploratory-qa` request.

## Coverage

Compose screens and components are the excluded UI scope. Generate and check coverage with:

```bash
./gradlew :app:koverXmlReportDebug
bash harness/scripts/check-coverage.sh app/build/reports/kover/reportDebug.xml
```
