#!/usr/bin/env bash
# Self-test for check-pr-risk-tier.sh (run locally and in CI).
set -euo pipefail

readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
readonly CHECK="${SCRIPT_DIR}/check-pr-risk-tier.sh"

tmpdir="$(mktemp -d)"
trap 'rm -rf "${tmpdir}"' EXIT

mkbody() {
  local tier="$1"
  local out="${tmpdir}/body-${tier}.md"
  cat >"${out}" <<EOF
## Review guide

### Behavior changes
None

### Decisions for the owner
None

### Read these files
n/a

### Evidence
n/a

### Not covered
n/a

### Risk tier
Tier ${tier}, smoke test for tier floor CI.

EOF
  echo "${out}"
}

mkfiles() {
  local out="${tmpdir}/files.txt"
  printf '%s\n' "$@" >"${out}"
  echo "${out}"
}

run_expect() {
  local expect_exit="$1"
  local label="$2"
  shift 2
  set +e
  PR_BODY_FILE="$1" PR_CHANGED_FILES_FILE="$2" bash "${CHECK}" >/dev/null 2>&1
  local got=$?
  set -e
  if (( got != expect_exit )); then
    echo "FAIL: ${label} (expected exit ${expect_exit}, got ${got})" >&2
    PR_BODY_FILE="$1" PR_CHANGED_FILES_FILE="$2" bash "${CHECK}" >&2 || true
    exit 1
  fi
  echo "ok: ${label}"
}

# Under-tier: Tier 3 path labeled Tier 1 (PR #84 class)
body1="$(mkbody 1)"
files_compose="$(mkfiles \
  "packages/a2ui-runtime-spring-web-starter/src/main/java/com/example/A2UiComposeExecutor.java")"
run_expect 1 "compose executor at Tier 1 fails" "${body1}" "${files_compose}"

body3="$(mkbody 3)"
run_expect 0 "compose executor at Tier 3 passes" "${body3}" "${files_compose}"

# Tier 0 docs-only
body0="$(mkbody 0)"
files_docs="$(mkfiles "docs/guides/foo.md" ".github/workflows/ci.yml")"
run_expect 0 "docs and CI at Tier 0 passes" "${body0}" "${files_docs}"

# Tier 2 floor: rest-api doc
body1b="$(mkbody 1)"
files_api="$(mkfiles "docs/rest-api.md")"
run_expect 1 "rest-api at Tier 1 fails" "${body1b}" "${files_api}"

body2="$(mkbody 2)"
run_expect 0 "rest-api at Tier 2 passes" "${body2}" "${files_api}"

echo "All check-pr-risk-tier tests passed."