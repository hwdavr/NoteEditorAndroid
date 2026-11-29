# AGENTS.md
Read this index first, then load the relevant workflow. Keep it under 120 lines.
---
## Project
Kotlin + Jetpack Compose + Room Android notes app. Treat it as a production product, not a demo.

**Tech stack**: Kotlin · Jetpack Compose · Material 3 · Navigation Compose · Room · Hilt · KSP · Java/Kotlin 17 · minSdk 24 / targetSdk 34
**Module structure**:
- `app/` — Android application module
- `UX/` — design assets
- `sharedContracts/` — OpenAPI contract + shared test scenarios
---
## Context Loading — L1 / L2 / L3
Load context in layers to keep the context window below 40% fill. More is not better.
| Layer | When | What to load |
|-------|------|-------------|
| **L1 — Always** | Every session | This file + `.agents/rules/android-architecture.md` + `.agents/rules/testing-strategy.md` |
| **L2 — Phase-triggered** | Per stage | Stage skill(s); Rule Applicability template for requirements/planning/review; `implementation-rules.md` during Implementation. Load conditional rules only when Required, excepted, or diff-triggered: `android-security.md` for SEC/security/AI/WebView/network/manifest; `testing-practices.md` for tests/review; `testing-runtime-evidence.md` for UI/navigation/visual/platform/runtime claims; design system for UI. |
| **L3 — On-demand** | When needed | `docs/knowledge/`, `sharedContracts/openapi.yaml`, feature evidence, and newly triggered rule details |

Load no unrelated context. Reconcile all ten triggers in requirements/planning/review; implementation follows approved decisions plus new triggers. For sliced-lane slices, run
`bash harness/scripts/print-context-index.sh --feature-dir "$FEATURE_DIR" --slice "$FEATURE_ID"` after selection; regenerate this disposable index when inputs change.
---
## Harness Structure
| Folder | Purpose |
|--------|---------|
| `.agents/workflows/` | **Start here.** Pick the workflow that matches the task. |
| `.agents/rules/` | Mandatory constraints (L1 core + L3 on-demand). |
| `.agents/skills/` | Stage guides (L2). |
| `.agents/gates/` | CI checks and review/release checklists. |
| `harness/templates/` | Standard output formats for plans, reviews, tests. |
| `harness/scripts/` | Validation scripts and contract test runners. |
| `.scratch/<YYYY-MM-DD>-<feature-id>/` | One dated workspace per feature or bug fix: plans, summary, design, evidence. |
| `docs/product/requirements/` | One living file per capability; a change's spec is its feature block under `## Planned changes`. |
| `docs/knowledge/` | Past bugs, pitfalls, architecture decisions (L3). |
| `docs/changes/` | Audit trail — one directory per delivered change. |
| `docs/product/product.md` | Product capabilities, roadmap, and the authoritative Harness Feature Tracker. |
---
## Agent Roles
Codex uses role profiles in `.codex/agents/`; other clients use equivalent roles.
---
## Workflow Routing — Mandatory Step Before Any Task
Before any task, identify its type, read the matching workflow or direct skill **in full**, and follow every stage before writing code.

| Task type | Read this file first |
|-----------|----------------------|
| New feature or enhancement, any size (Specify picks the single or sliced lane) | `.agents/workflows/harness-planning.md` |
| Bug, crash, regression, or unexpected behavior | `.agents/workflows/bug-fixing.md` |
| Appearance-only tweak an approved design or the design system already defines | `.agents/skills/android-ui-layer/SKILL.md` (direct lane; entry check + conformance review) |
| Implement an approved single-lane feature | `.agents/workflows/single-lane-generator.md` |
| Next slice of an approved sliced-lane feature | `.agents/workflows/sliced-lane-generator.md` |
| Sliced-lane evaluator findings (`To be fixed`) | `.agents/workflows/harness-fix.md` |
| Independent review: single lane / sliced lane | `.agents/workflows/feature-review.md` / `.agents/workflows/harness-evaluation.md` |
| Plan, approve, and execute feature acceptance | `.agents/workflows/feature-acceptance.md` (invokes `exploratory-qa` after approval) |
| Harness documentation, rule, gate, or evidence changes | `.agents/skills/harness-retrospective/SKILL.md` |

---
## Skills Index
Key skills under `.agents/skills/`:
- **Planning & Requirements**: `spec-driven-development`, `feature-specification`, `implementation-plan`
- **UX & Design**: `ux-design`, `ui-design-tool` (pen.dev or OpenPencil, set in `UX/design-tool.json`)
- **Implementation**: `android-implementation`, `android-ui-layer`, `api-contract-update`
- **Testing & Verification**: `android-testing`, `ui-verification`, `android-unit-test`, `android-instrumented-ui-test`, `shared-json-scenarios`
- **Review & Quality**: `code-quality-fix`, `android-code-review`, `code-review-and-quality`, `android-test-review`, `android-code-quality-checks`
- **Session & Knowledge**: `context-management`, `knowledge-capture`, `documentation-and-adrs`, `karpathy-guidelines`

---
## Non-negotiable Rules
- **No secrets in source code** — use `local.properties` + `BuildConfig`
- **No business logic in Composables**
- **No DTOs outside the data layer**
- **No hardcoded strings** — always `stringResource()`
- **All UI design, implementation, verification, and review must follow `docs/product/design_system.md`** — feature designs may override it only with an explicit user-approved exception
- **All interactive elements must have `testTag`**
- **Every new feature must have tests**
- **Platform-bound features** require a capability matrix and real instrumented boundary test; fake/JVM evidence is supplemental. Missing runtimes/devices/models/locales/permissions/services fail loudly, never PASS.
- **No dummy production code** — every function/branch/callback implements its requirement. No TODO/stubs/no-op handlers; follow `.agents/rules/implementation-rules.md`.
- **User approval before implementation** — approved `implementation-plan.md` + `test-plan.md` (feature-block SHA-256 recorded); sliced lane adds `tasks.md` + `feature_list.json`. `sliced-lane-generator` must not create a duplicate plan.
- **UI appearance is approved by conformance review, never a screenshot golden** — Pen-frame-size captures, structural checks, registered design-system components, user approval.
- **Every stage gate must pass before advancing** — do not skip gates
- **Every stage skill must be invoked through the available skill mechanism** — use the Skill tool when it is exposed. If unavailable, read the complete repository `SKILL.md`, follow it, and record the unavailable interface in stage evidence. Executable stage gates remain mandatory.
- **Every implementation plan has all ten Rule Applicability rows**: `Required`, `Not applicable — <feature-specific reason>`, or `Exception — approved by <user/date>`. `test-plan.md` links its `#rule-applicability` and maps Required rows to evidence. Reviews reconcile all ten.
- **Approval evidence lives on disk**, never memory: the approved feature block in `docs/product/requirements/` and the dated `.scratch/` workspace. Re-run the owning skill for missing artifacts; never skip stages.
- **Validate harness lifecycle state** — run `bash harness/scripts/check-feature-lifecycle.sh` before selecting tracked work and after every tracker transition. Folder location never represents status; the tracker and per-slice evidence do.
- **Stage completion requires evidence** — `summary.md` (or slice summary) cites an existing artifact path and one-line excerpt per completed stage. Link canonical scope/Rule Applicability; do not duplicate matrices, acceptance criteria, or slice metadata.
- **Fix root causes; no suppressions** (`@Suppress`, `@SuppressLint`, `tools:ignore`, ktlint/detekt disables, baselines, broader excludes) without explicit user approval of a documented false positive.
- **Instruction-file changes require approval** — before editing `.agents/rules/`, `.agents/workflows/`, or `.agents/skills/`, present the exact file list and proposed changes and get explicit user approval. Approval applies only to listed files; ask again if scope changes.
- **Fix instruction mismatches through a PR** — state conflicts/staleness across rules/workflows/skills/gates/templates and why repair is needed; raise a PR correcting the authoritative source.
- **Keep `docs/product/product.md` current** — update the Harness Feature Tracker, Current Product Capabilities, Product Portfolio Summary, and roadmap as delivery state changes. It is the sole lifecycle tracker for every feature and bug fix.

---
## Build Commands — run from project root
```bash
bash harness/scripts/check-full-source-rules.sh # repository-wide source rules
./gradlew assembleDebug              # build check
./gradlew testDebugUnitTest          # unit + integration tests
./gradlew :app:koverXmlReportDebug   # machine-readable coverage report
bash harness/scripts/check-coverage.sh app/build/reports/kover/reportDebug.xml
./gradlew ktlintCheck                # formatting
./gradlew detekt                     # static analysis
ANDROID_SERIAL=<device> bash harness/scripts/run-android-instrumented-tests.sh --all # Android instrumented tests
```

---
## Distribution Commands
Package and distribute to Firebase App Distribution: `./gradlew appDistributionUploadDebug` (Debug, v1.0-Debug) or `./gradlew appDistributionUploadRelease` (Release, v1.0-Release), both to MyAccounts.

## When you find a bug in the harness itself
Fix it immediately — update the relevant stage/rule/gate to prevent recurrence, and document in `docs/knowledge/pitfalls/` if it could affect future changes.
