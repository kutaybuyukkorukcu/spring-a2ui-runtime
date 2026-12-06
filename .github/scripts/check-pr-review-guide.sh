#!/usr/bin/env bash
# Fails when PR_BODY (or PR_BODY_FILE for local runs) is missing any review-guide
# heading listed at the top of .github/pull_request_template.md.
set -euo pipefail

TEMPLATE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/pull_request_template.md"
readonly TEMPLATE

body_source=env
if [[ -n "${PR_BODY_FILE:-}" ]]; then
  PR_BODY="$(<"${PR_BODY_FILE}")"
  body_source="file ${PR_BODY_FILE}"
elif [[ -z "${PR_BODY:-}" ]]; then
  echo "error: set PR_BODY or PR_BODY_FILE" >&2
  exit 2
fi

mapfile -t required_headings < <(grep -E '^#{2,3} ' "${TEMPLATE}")

if [[ ${#required_headings[@]} -eq 0 ]]; then
  echo "error: no headings found in ${TEMPLATE}" >&2
  exit 2
fi

missing=()
for heading in "${required_headings[@]}"; do
  if ! grep -Fq -- "${heading}" <<<"${PR_BODY}"; then
    missing+=("${heading}")
  fi
done

if [[ ${#missing[@]} -gt 0 ]]; then
  echo "Missing required review-guide headings (from ${TEMPLATE}, body via ${body_source}):"
  printf '  %s\n' "${missing[@]}"
  exit 1
fi

echo "All ${#required_headings[@]} required review-guide headings present."