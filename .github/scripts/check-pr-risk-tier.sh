#!/usr/bin/env bash
# Fails when the declared Risk tier in PR_BODY is below the ADR 005 minimum for PR_CHANGED_FILES.
set -euo pipefail

readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=risk-tier-path-rules.sh
source "${SCRIPT_DIR}/risk-tier-path-rules.sh"

body_source=env
if [[ -n "${PR_BODY_FILE:-}" ]]; then
  PR_BODY="$(<"${PR_BODY_FILE}")"
  body_source="file ${PR_BODY_FILE}"
elif [[ -z "${PR_BODY:-}" ]]; then
  echo "error: set PR_BODY or PR_BODY_FILE" >&2
  exit 2
fi

if [[ -n "${PR_CHANGED_FILES_FILE:-}" ]]; then
  mapfile -t changed_files <"${PR_CHANGED_FILES_FILE}"
elif [[ -n "${PR_CHANGED_FILES:-}" ]]; then
  mapfile -t changed_files <<<"${PR_CHANGED_FILES}"
else
  echo "error: set PR_CHANGED_FILES or PR_CHANGED_FILES_FILE" >&2
  exit 2
fi

# Drop empty lines
filtered=()
for f in "${changed_files[@]}"; do
  [[ -n "${f}" ]] && filtered+=("${f}")
done
changed_files=("${filtered[@]}")

if [[ ${#changed_files[@]} -eq 0 ]]; then
  echo "No changed files; skipping risk-tier floor check."
  exit 0
fi

required_tier=0
tier3_triggers=()
tier2_triggers=()
for path in "${changed_files[@]}"; do
  t="$(tier_for_path "${path}")"
  if (( t > required_tier )); then
    required_tier="${t}"
  fi
  if (( t >= 3 )); then
    tier3_triggers+=("${path}")
  elif (( t == 2 )); then
    tier2_triggers+=("${path}")
  fi
done

# Extract ### Risk tier section (until next ### at same level or EOF)
risk_section="$(
  awk '
    /^### Risk tier[[:space:]]*$/ { capture=1; next }
    capture && /^### / { exit }
    capture { print }
  ' <<<"${PR_BODY}"
)"

declared_tier=-1
if [[ -n "${risk_section}" ]]; then
  while read -r line; do
    if [[ "${line}" =~ [Tt]ier[[:space:]]*([0-3]) ]]; then
      declared_tier="${BASH_REMATCH[1]}"
      break
    fi
  done <<<"${risk_section}"
fi

if (( declared_tier < 0 )); then
  echo "error: could not parse declared tier from ### Risk tier (body via ${body_source})." >&2
  echo "Write e.g. 'Tier 2, because …' in that section." >&2
  exit 2
fi

if (( declared_tier < required_tier )); then
  echo "Risk tier under ADR 005 floor (body via ${body_source})."
  echo "  Declared: Tier ${declared_tier}"
  echo "  Required minimum: Tier ${required_tier} (highest tier among changed paths)"
  echo "  A plan or review guide may raise the tier but never lower it below this floor."
  if ((${#tier3_triggers[@]} > 0)); then
    echo "  Tier 3 triggers:"
    printf '    %s\n' "${tier3_triggers[@]}"
  fi
  if ((${#tier2_triggers[@]} > 0)) && (( required_tier >= 2 )); then
    echo "  Tier 2 triggers:"
    printf '    %s\n' "${tier2_triggers[@]}"
  fi
  echo "See docs/adr/005-verification-framework.md#risk-tiered-review-policy and .cursor/rules/merge-gate.mdc"
  exit 1
fi

echo "Risk tier OK: declared Tier ${declared_tier}, required minimum Tier ${required_tier} (${#changed_files[@]} path(s))."