---
name: design-to-ui
description: Design-source steps for a quick-change appearance kind whose target is a .fig/.pen frame the user names. Resolves the frame, extracts its layout, writes a minimal contract, implements, verifies.
---

# Design to UI

The design-source procedure for the [`quick-change`](../../workflows/quick-change.md) `appearance`
kind when the target is a frame the user names. `quick-change` owns the entry check, the record
(`intent.md`), the go-ahead, the gates, and closing; this skill supplies the frame-specific steps it
calls and waives none of their gates. `$WS` below is the quick-change `$CHANGE_DIR`. Invoke each
skill with the Skill tool when available; otherwise read its complete `SKILL.md`, follow it, and
record the missing interface once under `## Result`.

| quick-change stage | Steps here |
|---|---|
| Stage 1 — Record (before the go-ahead) | 2 Resolve the design, 3 Minimal contract; the per-state differences go in the record's `## Differences` |
| Stage 2 — Implement | 5 Implement |
| Stage 3 — Gates | 6 Verify |

## 2. Resolve the design (read-only)

- Use `ui-design-tool` to read `UX/design-tool.json` and load only its adapter. Never edit the
  design source in this skill.
- Locate the frame with the adapter's inspect commands (`tree`, `node`). The node must be the
  top-level screen frame, not a nested group, key, or instance (see
  `docs/changes/harness-retro-2026-11-14-design-source-of-truth`). Ask only when several frames match.
- Each frame for this screen is one state (default, sheet open, empty, ...). States without a frame
  are out of scope; say so.
- Report fonts or assets the project lacks. A substituted export is not authoritative.

## 3. Minimal contract

In `$WS` (the quick-change change folder) create:

- `design/mockup_<screen>_<state>.png`: the adapter's frame export at scale 1 (frame dp size).
- `design/mockup_<screen>_<state>.layout.json`: the adapter's extraction script. OpenPencil:

  ```bash
  python3 harness/scripts/design_adapters/openpencil_layout.py --source <source.fig> \
    --node <frame-id> --out "$WS/design/mockup_<screen>_<state>.layout.json"
  ```

  pen.dev has no extractor yet: report the state as blocked. Never hand-author the layout or derive
  it from the PNG. Re-extract after any source change (the gate compares `source_sha256`).
- `UI_contract.md`: only `## Screen States` from `harness/templates/UI_contract-template.md`, all
  columns filled, `Plan stage` = `UI-1`, `UI-2`, ...
- `test-plan.md`: only `## UI State Verification` (Stage ID, review capture, structural check,
  command), naming the existing capture and structural tests for each stage.

Validate before implementation:

```bash
python3 harness/scripts/check-ui-contract.py "$WS/UI_contract.md" \
  --design-system docs/product/design_system.md --project-root .
```

## 5. Implement

Invoke `android-ui-layer` and follow its Execute steps 3 (Composable) and 6 (strings), and the Done
When items that apply to Composable and resource edits. Its ViewModel, mapper, navigation, and
analytics steps are out of scope; record UiState coverage as not applicable (no state change).

- Take gaps, paddings, sizes, line heights, and icon identities from `layout.json`. Use the
  matching semantic token; where none is within the contract tolerance (4dp), it is a design-system
  exception the user approves in Stage 1, not a raw value.
- Preserve testTags, semantics and content descriptions, enabled state, callbacks, and analytics.
- Edit only existing `ui/` Composables and UI resources (strings, drawables, fonts), plus theme
  tokens only with `**Shared change**: Approved — …` in the record. Use `stringResource()` and the localization rules.

## 6. Verify

Invoke `ui-verification` with `FEATURE_DIR=$WS`; the minimal contract and test plan stand in for
the planned artifacts. Run all of it: static checks, review captures into `$WS/evidence/ui/`,
structural checks, `compose-ui-comparison.py`, pre-review findings with at most 3 fix loops, user
approval per state, `ui_verification.json`, and both validators. Reuse existing capture and
structural tests; add a narrowly scoped one only when none covers the state. Also run
`git diff --check`. A missing build, runtime, or capture leaves verification incomplete: name the
blocker and never report the gate as passed. Record the results under the record's `## Result`.
