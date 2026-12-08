---
name: android-implementation
description: Implement an Android feature across affected data, domain, and UI layers.
---

# Skill — Android Implementation (Data + Domain + UI)

## Purpose
Implement only the layers affected by the approved change, in small verified increments.
Do not load or execute a Data, Domain, or UI section merely because another layer is in scope.

> This is the **compact implementation stage** used by the `sliced-lane-generator` workflow and single-change plans (`bug-fixing`, `api-contract-update`).
> For granular layer-by-layer control, use the individual stages `android-data-layer/SKILL.md`, `android-domain-layer/SKILL.md`, and `android-ui-layer/SKILL.md`.

---

## Load

**At a new session, load L1:**
- rule `ARCH` (skip if already loaded this session — L1 is session-scoped)
- rule `IMPL` (skip if already loaded this session)
- rule `TEST` is auto-loaded as a system rule — do not re-read

**Then load only triggered context:**
- rule `API` when API is `Required` or excepted
- rules `SUI`, `L10N`, `docs/product/design_system.md`, `UI_contract.md`, and its Pen/reference mappings when the slice affects UI
- rules `NAV`, `ANL`, and `OBS` only when their Rule Applicability decision is `Required` or excepted
- rule `SEC` when `SEC` is Required or excepted, or the slice newly triggers authentication, sensitive storage, URI/IPC, exported components, networking/TLS, WebView, AI/model, SDK, or release-security scope

**Single-change plan (`bug-fixing`, `api-contract-update`)**, all in `$FEATURE_DIR`:
- `implementation-plan.md` — the approved plan: Rule Applicability, file list, UiState, UI State Stages and their reused registered components
- The approved `specs/` deltas and `intent.md` in `$FEATURE_DIR` — requirements, scenarios, stories, navigation
- `UI_contract.md` — state behavior, controls, copy, fixtures, reused components, and Pen/reference mappings (if UI changes involved)
- `design/` — `*.layout.json` (extracted from the design source: the sizes, gaps, paddings, text sizes, line heights and copy to implement) and the PNG exports (review aid only; view them, never measure them)

**Sliced lane** (`sliced-lane-generator`):
- From the common harness root, run `bash harness/scripts/print-context-index.sh --platform android --feature-dir "$FEATURE_DIR" --slice "$FEATURE_ID"` and use its hashes and source pointers.
- Read only the selected story's `tasks.md` section, its mapped requirements in the `specs/` deltas, its row in the plan's `## Slices` table (UI, visual-verification, and journey flags), and its Acceptance Coverage rows in `implementation-plan.md`. A legacy workspace reads its `test-plan.md` rows and `feature_list.json` entry instead.
- Work the slice's tasks in order. When a task is finished and its gates are green, tick its checkbox in `tasks.md` with the commit hash; a slice cannot be `passing` while any of its tasks is unchecked.
- Read the summary only for execution-stage evidence, blockers, and decisions made after approval; never treat it as a second requirement source.

---

## Execute

Use the approved plan or generated context index to select the affected layers. Skip
unaffected sections and their checklist rows; a skipped layer must be recorded as
`Not applicable — <slice-specific reason>`, never silently treated as completed.

### Layer 1 — Data Layer
1. **API / DTO**: If API changed, update `sharedContracts/openapi.yaml` first. Add/modify DTOs in `data/remote/dto/`. Optional fields use `T?`. Enums must decode with an unknown/fallback case defensively.
2. **Room / Persistence**: Room entity in `data/local/`. Update DAO queries and increment `AppDatabase` version with migration.
3. **Repository**: Implement in Data layer. Explicitly map DTO → Domain model inside repository (**never pass DTOs to upper layers**). Translate API errors to domain errors before leaving this layer. Handle null defensively: `dto.field ?: defaultValue`.

---

### Layer 2 — Domain Layer
1. **Domain Models**: Data classes only. Import **no Android framework classes** (`Context`, `Bundle`, SDK types). Add UNKNOWN/fallback to enums.
2. **Repository Interface**: Define signatures in domain layer with domain models and `suspend` functions / `Flow`. Framework-independent.
3. **Use Cases**: One use case does one thing. Owns business validation, filtering, sorting, and coordination. Never call data sources directly or import UI frameworks.

---

### Layer 3 — UI Layer
1. **ViewModel**: `StateFlow<UiState>` — one per screen. Handle all states: loading, success, empty, error, retry. Call use cases only (**never call repositories or data sources directly**). Emit one-off events via `Channel<Event>`. Add structured logs only when OBS is `Required`.
2. **UI Models & Mappers**: Create UI models and Domain → UI mappers in Presentation layer when formatting is needed.
3. **Composable Screen**: Split into stateless `Content` + stateful `Screen` wrapper. Read the state's `*.layout.json` and view its mockup before writing UI; take dimensions, gaps, paddings and text metrics from the layout, never from the PNG. All text via `stringResource()` (**no hardcoded strings**). Add `Modifier.testTag("stable_name")` to all interactive elements. Follow `docs/product/design_system.md` semantic tokens. If the slice owns visual verification (Visual verification Yes in the plan's `## Slices`), implement capture per contract.
4. **Navigation, Analytics & Strings**: Update nav graph with serializable args when NAV is `Required`. Fire analytics from ViewModel (not Composables) when ANL is `Required`; otherwise keep `analytics: none`. Add strings to `res/values/strings.xml`.

---

## Output

Record the stage from the common harness root once the build passes: `python3 harness/scripts/record-stage.py "$FEATURE_DIR" --stage Implementation --platform android -- ./android/gradlew -p android assembleDebug` (sliced lane: `--stage Implement --slice <feature_id>`). It is recorded only on exit 0. List the changed files in `$FEATURE_DIR/summary.md` (the slice's `## Slice <ID>` section in the sliced lane); never edit the Stage Progress table.

---

## Done When

**This stage is complete when every applicable Execute section rule is mechanically verified:**
- [ ] All layer rules from Execute sections above are satisfied (no DTO leaks, no business logic in Views, no dummy code, etc.)
- [ ] Rule Applicability decisions are implemented or retained with their approved rationale
- [ ] Build compiles without errors (full `./gradlew assembleDebug` gate runs at Code Quality Fix)

**APPROVED →** Return to the active workflow file.
