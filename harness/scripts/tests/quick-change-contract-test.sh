#!/usr/bin/env bash
# Contract test for check-quick-change.sh: valid quick changes of every kind pass; each out-of-lane case fails.
set -euo pipefail
. "$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/harness-common.sh"

SCRIPT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/check-quick-change.sh"
ARCHIVE="$HARNESS_COMMON_SCRIPTS/archive-change.py"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

fail() { echo "FAIL: $1" >&2; exit 1; }

# write_intent <dir> <status> <kind> <scenario> <entry-box> [tests-body]
write_intent() {
  mkdir -p "$1"
  local RA=""
  [ "$3" = behavior ] && RA="$RA_TABLE"
  [ "$3" = appearance ] && RA="$APPEARANCE_BLOCK"
  local tests="${6:-- \`EditorViewModelTest.rule\` — preserved behavior
  - GREEN: testDebugUnitTest → 12 passed}"
  cat > "$1/intent.md" <<MD
# qc-1 — tweak

**Lane**: quick-change
**Kind**: $3
**Status**: $2
**Input**: "tweak"

## Intent

Change the rule.

## Entry Check

- $5 Logic only
- [x] No new screen
- [x] Scenario rule
- [x] UI components
- [x] Bug reproduction
- [x] File limit
$RA
## Scenario Affected

$4

## Files

- \`app/src/main/java/a/ui/EditorViewModel.kt\` — rule

## Tests

$tests

## Result

testDebugUnitTest exit 0, 12 tests
MD
}
RED_GREEN='- `EditorViewModelTest.rule` — AC-004
  - RED: testDebugUnitTest → 1 failed
  - GREEN: testDebugUnitTest → 12 passed'
OK="Approved — user, 2026-11-15"
RA_TABLE='
## Rule Applicability

| Rule ID | Decision | Reason |
|---|---|---|
| ARCH | Required | layers |
| IMPL | Required | branches |
| TEST | Required | tests |
| SUI | Required | screen edit |
| L10N | Required | copy |
| NAV | Not applicable — no route change | |
| API | Not applicable — no API | |
| OBS | Not applicable — no boundary | |
| ANL | Not applicable — analytics: none | |
| SEC | Not applicable — no security boundary | |

## Approach

- Repository sorts brushes; ViewModel exposes `sortOrder` in UiState
- Screen adds a toggle from the registered `SegmentedToggle`
'
APPEARANCE_BLOCK='
**Design source**: `UX/editor.fig` node `12:34` (default)

## Differences

| State | Element | Reference value | Current code value | File |
|---|---|---|---|---|
| default | toolbar gap | 16dp (`spacing.md`) | 12dp | `EditorScreen.kt` |
'
STRUCT_TESTS='- `EditorStructureTest.default` — structural check of tags
  - GREEN: testDebugUnitTest → 12 passed'
UI_TESTS='- `EditorViewModelTest.rule` — AC-004
  - RED: testDebugUnitTest → 1 failed
  - GREEN: testDebugUnitTest → 12 passed
- `EditorStructureTest.default` — structural check of tags'
added() { # <file> <n-requirements> <n-new-scenarios>
  { printf '# Drawing — delta\n\n## ADDED Requirements\n'
    local i j ac=10
    for ((i = 1; i <= $2; i++)); do
      printf '\n### Requirement: FR-02%s New\nThe app SHALL y.\n' "$i"
      for ((j = 0; j < $3; j++)); do printf '\n#### Scenario: AC-0%s new\n- **WHEN** c\n- **THEN** d\n' "$ac"; ac=$((ac + 1)); done
    done; } > "$1"
}

new_repo() { # <name> -> repo path with one base commit on main, working branch checked out
  local r="$TMP/$1"
  mkdir -p "$r/app/src/main/java/a/ui" "$r/app/src/main/java/a/data" "$r/app/src/test/java/a" "$r/docs/product/requirements"
  git -C "$r" init -q -b main
  git -C "$r" config user.email t@t; git -C "$r" config user.name t
  echo "class EditorViewModel" > "$r/app/src/main/java/a/ui/EditorViewModel.kt"
  printf '# Drawing\n\n## Requirements\n\n### Requirement: FR-002 Brush\nThe app SHALL x.\n\n#### Scenario: AC-004 size\n- **WHEN** a\n- **THEN** b\n' \
    > "$r/docs/product/requirements/drawing.md"
  git -C "$r" add -A; git -C "$r" commit -qm base
  git -C "$r" checkout -qb work
  echo "$r"
}

expect_pass() { "$SCRIPT" "$@" >/dev/null 2>&1 || { "$SCRIPT" "$@" || true; fail "expected PASS: $*"; }; }
expect_fail() { # <pattern> <args...>
  local pat="$1"; shift
  local out
  if out="$("$SCRIPT" "$@" 2>&1)"; then fail "expected FAIL ($pat): $*"; fi
  printf '%s' "$out" | grep -q -- "$pat" || fail "wrong failure for $pat: $out"
}
delta() { # <file> <extra-scenarios...>
  { printf '# Drawing — delta\n\n## MODIFIED Requirements\n\n### Requirement: FR-002 Brush\nThe app SHALL x.\n\n#### Scenario: AC-004 size\n- **WHEN** a\n- **THEN** b\n'
    for ac in "${@:2}"; do printf '\n#### Scenario: %s extra\n- **WHEN** c\n- **THEN** d\n' "$ac"; done; } > "$1"
}

# 1. valid refactor passes scope, then completes with Archived + recorded self-check
R="$(new_repo ok)"; C="$R/.scratch/2026-11-15-qc-1"
echo "class EditorViewModel { val x = 1 }" > "$R/app/src/main/java/a/ui/EditorViewModel.kt"
echo "class EditorViewModelTest" > "$R/app/src/test/java/a/EditorViewModelTest.kt"
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
expect_pass "$C" --base main
expect_fail "Archived" "$C" --base main --complete
sed -i.bak 's/^\*\*Status\*\*:.*/**Status**: Archived — 2026-11-15/' "$C/intent.md"
expect_fail "Self-check" "$C" --base main --complete
printf 'Self-check: pass\n' >> "$C/intent.md"
expect_pass "$C" --base main --complete

# 2. record shape: draft, unchecked entry, missing lane marker, unknown kind
R="$(new_repo record)"; C="$R/.scratch/2026-11-15-qc-1"
write_intent "$C" "Draft" refactor "None — refactor" "[x]"
expect_fail "Approved or Archived" "$C" --base main
write_intent "$C" "$OK" refactor "None — refactor" "[ ]"
expect_fail "unchecked" "$C" --base main
write_intent "$C" "$OK" hotfix "None — refactor" "[x]"
expect_fail "Kind" "$C" --base main
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
sed -i.bak '/^\*\*Lane\*\*/d' "$C/intent.md"
expect_fail "Lane" "$C" --base main

# 3. scope: resources, Composables, file cap
R="$(new_repo scope)"; C="$R/.scratch/2026-11-15-qc-1"
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
mkdir -p "$R/app/src/main/res/values"; echo "<resources/>" > "$R/app/src/main/res/values/strings.xml"
expect_fail "outside quick-change scope" "$C" --base main
rm -r "$R/app/src/main/res"
printf '@Composable\nfun Screen() {}\n' > "$R/app/src/main/java/a/ui/Screen.kt"
expect_fail "@Composable" "$C" --base main
rm "$R/app/src/main/java/a/ui/Screen.kt"
for i in 1 2 3 4 5 6; do echo "class U$i" > "$R/app/src/main/java/a/ui/U$i.kt"; done
expect_fail "limit 5" "$C" --base main

# 4. data-layer logic passes; DAO, entity, migration, Retrofit, and DTO changes fail
R="$(new_repo data)"; C="$R/.scratch/2026-11-15-qc-1"
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
echo "class PhotoRepository { fun sorted() = 1 }" > "$R/app/src/main/java/a/data/PhotoRepository.kt"
expect_pass "$C" --base main
for code in '@Dao interface PhotoDao' '@Entity data class Photo(val id: Int)' 'val M = Migration(1, 2) {}' 'import retrofit2.http.GET'; do
  printf '%s\n' "$code" > "$R/app/src/main/java/a/data/Contract.kt"
  expect_fail "outside quick-change scope" "$C" --base main
done
rm "$R/app/src/main/java/a/data/Contract.kt"
echo "data class PhotoDto(val id: Int)" > "$R/app/src/main/java/a/data/PhotoDto.kt"
expect_fail "DTO/API contract" "$C" --base main

# 5. behavior: one capability delta (<=1 ADDED requirement, MODIFIED allowed, <=3 new scenarios),
#    RED/GREEN recorded, ten Rule Applicability rows with NAV/API/SEC not Required
R="$(new_repo behavior)"; C="$R/.scratch/2026-11-15-qc-1"
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
expect_fail "exactly one specs" "$C" --base main
mkdir -p "$C/specs"
added "$C/specs/drawing.md" 1 2
expect_pass "$C" --base main
added "$C/specs/drawing.md" 2 1
expect_fail "limit 1" "$C" --base main
printf '# Drawing — delta\n\n## REMOVED Requirements\n\n### Requirement: FR-002 Brush\n' > "$C/specs/drawing.md"
expect_fail "may not REMOVE" "$C" --base main
delta "$C/specs/drawing.md" AC-010 AC-011 AC-012
expect_pass "$C" --base main
delta "$C/specs/drawing.md" AC-010 AC-011 AC-012 AC-013
expect_fail "limit 3" "$C" --base main
delta "$C/specs/drawing.md" AC-010
sed -i.bak '/^| SEC |/d' "$C/intent.md"
expect_fail "missing the SEC row" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
sed -i.bak 's/^| NAV | Not applicable — no route change |/| NAV | Required |/' "$C/intent.md"
expect_fail "NAV is Required" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
sed -i.bak 's/^| OBS | Not applicable — no boundary |/| OBS | maybe |/' "$C/intent.md"
expect_fail "OBS: decision must be" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
sed -i.bak '/^## Rule Applicability/,/^| SEC |/d' "$C/intent.md"
expect_fail "must record '## Rule Applicability'" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
sed -i.bak '/^## Approach/,/^- Screen adds/d' "$C/intent.md"
expect_fail "must record '## Approach'" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]" "$RED_GREEN"
sed -i.bak 's/^- Repository sorts.*/- <data flow>/; s/^- Screen adds.*/- <components>/' "$C/intent.md"
expect_fail "no filled bullet" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-004" "[x]"
expect_fail "RED:" "$C" --base main
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
expect_fail "must not have specs" "$C" --base main

# 5b. closing a behavior change: hand-set Archived fails until archive-change.py merges the delta
R="$(new_repo archive)"; C="$R/.scratch/2026-11-15-qc-1"
mkdir -p "$C/specs"; added "$C/specs/drawing.md" 1 1
write_intent "$C" "$OK" behavior "drawing.md#AC-010" "[x]" "$RED_GREEN"
printf 'Self-check: pass\n' >> "$C/intent.md"
cp "$C/intent.md" "$C/intent.approved"
sed -i.bak 's/^\*\*Status\*\*:.*/**Status**: Archived — 2026-11-15/' "$C/intent.md"
expect_fail "run archive-change.py" "$C" --base main --complete
mv "$C/intent.approved" "$C/intent.md"
python3 "$ARCHIVE" "$C" --project-root "$R" >/dev/null 2>&1 || { python3 "$ARCHIVE" "$C" --project-root "$R" || true; fail "archive-change.py failed on fixture"; }
grep -q 'FR-021' "$R/docs/product/requirements/drawing.md" || fail "archive-change.py did not merge FR-021"
expect_pass "$C" --base main --complete

# 6. bug-fix: cites the violated scenario, RED/GREEN recorded, no specs
R="$(new_repo bugfix)"; C="$R/.scratch/2026-11-15-qc-1"
echo "class EditorViewModel { val fixed = true }" > "$R/app/src/main/java/a/ui/EditorViewModel.kt"
write_intent "$C" "$OK" bug-fix "drawing.md#AC-004" "[x]" "$RED_GREEN"
expect_pass "$C" --base main
write_intent "$C" "$OK" bug-fix "drawing.md#AC-004" "[x]"
expect_fail "RED:" "$C" --base main
write_intent "$C" "$OK" bug-fix "None — refactor" "[x]" "$RED_GREEN"
expect_fail "AC-###" "$C" --base main
write_intent "$C" "$OK" bug-fix "drawing.md#AC-004" "[x]" "$RED_GREEN"
mkdir -p "$C/specs"; delta "$C/specs/drawing.md"
expect_fail "must not have specs" "$C" --base main

# 7. test-only: tests pass; any production change fails
R="$(new_repo testonly)"; C="$R/.scratch/2026-11-15-qc-1"
echo "class EditorViewModelTest" > "$R/app/src/test/java/a/EditorViewModelTest.kt"
write_intent "$C" "$OK" test-only "None — test-only" "[x]"
expect_pass "$C" --base main
echo "class EditorViewModel { val x = 2 }" > "$R/app/src/main/java/a/ui/EditorViewModel.kt"
expect_fail "test-only change must not modify production" "$C" --base main

# 8. behavior on existing screens: existing Composable + strings pass with a structural test;
#    new Composable file, NavHost, missing structural test, and >12 files fail; refactor still may not
R="$(new_repo ui)"; C="$R/.scratch/2026-11-15-qc-1"
git -C "$R" checkout -q main
printf '@Composable\nfun EditorScreen() {}\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
git -C "$R" add -A; git -C "$R" commit -qm screen
git -C "$R" checkout -qB work main
mkdir -p "$C/specs"; delta "$C/specs/drawing.md" AC-010
printf '@Composable\nfun EditorScreen() { Toggle() }\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
mkdir -p "$R/app/src/main/res/values"; echo "<resources/>" > "$R/app/src/main/res/values/strings.xml"
write_intent "$C" "$OK" behavior "drawing.md#AC-010" "[x]" "$UI_TESTS"
expect_pass "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-010" "[x]" "$RED_GREEN"
expect_fail "structural semantics test" "$C" --base main
write_intent "$C" "$OK" behavior "drawing.md#AC-010" "[x]" "$UI_TESTS"
printf '@Composable\nfun NewPanel() {}\n' > "$R/app/src/main/java/a/ui/NewPanel.kt"
expect_fail "new @Composable file" "$C" --base main
rm "$R/app/src/main/java/a/ui/NewPanel.kt"
printf 'fun Graph() { NavHost(x) }\n' > "$R/app/src/main/java/a/ui/Nav.kt"
expect_fail "NavHost" "$C" --base main
rm "$R/app/src/main/java/a/ui/Nav.kt"
for i in $(seq 1 12); do echo "class V$i" > "$R/app/src/main/java/a/ui/V$i.kt"; done
expect_fail "limit 12" "$C" --base main
rm "$R"/app/src/main/java/a/ui/V*.kt
rm -r "$C/specs" "$R/app/src/main/res"
write_intent "$C" "$OK" refactor "None — refactor" "[x]"
expect_fail "only a behavior or appearance quick change" "$C" --base main

# 9. appearance: existing ui/ Composables + strings/drawables pass with design source, Differences,
#    and a structural test; logic files, new files, theme without approval, NavHost, specs, and a
#    close without an approved ui_verification.json fail
R="$(new_repo appearance)"; C="$R/.scratch/2026-11-23-qc-1"
git -C "$R" checkout -q main
printf '@Composable\nfun EditorScreen() {}\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
mkdir -p "$R/app/src/main/java/a/ui/theme"; echo "val Gap = 12" > "$R/app/src/main/java/a/ui/theme/Spacing.kt"
git -C "$R" add -A; git -C "$R" commit -qm screen
git -C "$R" checkout -qB work main
printf '@Composable\nfun EditorScreen() { Spacer(16) }\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
mkdir -p "$R/app/src/main/res/values" "$R/app/src/main/res/drawable"
echo "<resources/>" > "$R/app/src/main/res/values/strings.xml"; echo "<vector/>" > "$R/app/src/main/res/drawable/ic_brush.xml"
write_intent "$C" "$OK" appearance "None — appearance" "[x]" "$STRUCT_TESTS"
expect_pass "$C" --base main
write_intent "$C" "$OK" appearance "None — appearance" "[x]"
expect_fail "structural semantics test" "$C" --base main
write_intent "$C" "$OK" appearance "None — appearance" "[x]" "$STRUCT_TESTS"
sed -i.bak '/^\*\*Design source\*\*/d' "$C/intent.md"
expect_fail "Design source" "$C" --base main
write_intent "$C" "$OK" appearance "None — appearance" "[x]" "$STRUCT_TESTS"
sed -i.bak 's/^| default | toolbar gap.*/| <state> | <element> | <ref> | <code> | <path> |/' "$C/intent.md"
expect_fail "no filled row" "$C" --base main
write_intent "$C" "$OK" appearance "drawing.md#AC-004" "[x]" "$STRUCT_TESTS"
expect_fail "None — appearance" "$C" --base main
write_intent "$C" "$OK" appearance "None — appearance" "[x]" "$STRUCT_TESTS"
echo "class EditorViewModel { val y = 2 }" > "$R/app/src/main/java/a/ui/EditorViewModel.kt"
expect_fail "ui/ Composables only" "$C" --base main
git -C "$R" checkout -q -- app/src/main/java/a/ui/EditorViewModel.kt
printf '@Composable\nfun NewPanel() {}\n' > "$R/app/src/main/java/a/ui/NewPanel.kt"
expect_fail "new file" "$C" --base main
rm "$R/app/src/main/java/a/ui/NewPanel.kt"
echo "val Gap = 16" > "$R/app/src/main/java/a/ui/theme/Spacing.kt"
expect_fail "Shared change" "$C" --base main
printf '**Shared change**: Approved — user, 2026-11-23\n' >> "$C/intent.md"
expect_pass "$C" --base main
git -C "$R" checkout -q -- app/src/main/java/a/ui/theme/Spacing.kt
printf '@Composable\nfun EditorScreen() { NavHost(x) }\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
expect_fail "NavHost" "$C" --base main
printf '@Composable\nfun EditorScreen() { Spacer(16) }\n' > "$R/app/src/main/java/a/ui/EditorScreen.kt"
mkdir -p "$C/specs"; delta "$C/specs/drawing.md"
expect_fail "must not have specs" "$C" --base main
rm -r "$C/specs"
write_intent "$C" "$OK" appearance "None — appearance" "[x]" "$STRUCT_TESTS"
printf 'Self-check: pass\n' >> "$C/intent.md"
sed -i.bak 's/^\*\*Status\*\*:.*/**Status**: Archived — 2026-11-23/' "$C/intent.md"
expect_fail "ui_verification.json" "$C" --base main --complete
printf '{"state_results": [{"state_id": "default", "review_decision": "changes_requested", "result": "FAIL"}]}' > "$C/ui_verification.json"
expect_fail "not approved and PASS" "$C" --base main --complete
printf '{"state_results": [{"state_id": "default", "review_decision": "approved", "result": "PASS"}]}' > "$C/ui_verification.json"
expect_pass "$C" --base main --complete

# 10. split layout: the change record lives in the common harness repo while the code lives in an
#     app submodule repo. The diff must come from the app repo (the current repo when it is nested
#     inside the docs repo, or HARNESS_PROJECT_ROOT); otherwise production edits go uncounted.
D="$(new_repo split-docs)"; C="$D/.scratch/2026-11-15-qc-1"
A="$D/android/App"
mkdir -p "$A/app/src/main/java/a/ui" "$A/app/src/test/java/a"
git -C "$A" init -q -b main
git -C "$A" config user.email t@t; git -C "$A" config user.name t
echo "class EditorViewModel" > "$A/app/src/main/java/a/ui/EditorViewModel.kt"
git -C "$A" add -A; git -C "$A" commit -qm base
git -C "$A" checkout -qb work
echo "class EditorViewModelTest" > "$A/app/src/test/java/a/EditorViewModelTest.kt"
write_intent "$C" "$OK" test-only "None — test-only" "[x]"
(cd "$A" && expect_pass "$C" --base main) || exit 1
echo "class EditorViewModel { val x = 2 }" > "$A/app/src/main/java/a/ui/EditorViewModel.kt"
(cd "$A" && expect_fail "test-only change must not modify production" "$C" --base main) || exit 1
HARNESS_PROJECT_ROOT="$A" expect_fail "test-only change must not modify production" "$C" --base main

echo "PASS: quick-change contract (refactor, behavior incl. existing-screen UI, appearance, bug-fix, test-only, and data-logic changes accepted; record, scope, contract-code, file-cap, delta, scenario-count, Rule Applicability, Approach, design-source, Differences, logic-file, theme-approval, ui_verification, central-spec merge, structural-test, RED/GREEN, and test-only violations rejected)."
