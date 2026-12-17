#!/usr/bin/env bash
# Single source of truth for ADR 005 path → minimum risk tier.
# Sourced by check-pr-risk-tier.sh and test-check-pr-risk-tier.sh.
# Tier 3 list matches docs/adr/005-verification-framework.md and merge-gate.mdc.

# Returns minimum tier (0–3) for one changed path via stdout.
tier_for_path() {
  local path="$1"

  # Tier 3 — shared mutable state, concurrency, idempotency, retries, timeouts, caches,
  # compose threading, security-sensitive ingress.
  case "${path}" in
    *A2UiIngressDeduper* | *A2UiPendingRendererCalls* | *A2UiActionService* \
    | *A2UiComposeExecutor* | *A2UiRendererCallGuard* | *DynamicGenerationAdapter* \
    | *ParallelTwoHop* | *IngressIdempotency* | *IngressMapProperty* \
    | *IngressDeduper* | *PendingRendererCalls* \
    | */idempotency/* | */concurrency/*)
      echo 3
      return
      ;;
  esac

  # Tier 2 — public API, wire, schemas, auto-configuration defaults, contract docs
  case "${path}" in
    *agent_to_renderer.json* | *renderer_to_agent.json* | *common_types.json* \
    | */catalog.json | */catalogs/* \
    | *A2UiErrorCode* | *A2UiActionErrorCodes* | *SurfaceErrorCodes* \
    | */autoconfigure/* \
    | docs/rest-api.md)
      echo 2
      return
      ;;
  esac

  # Tier 0 — docs, plans, CI/scripts (excluding runtime packages), comments-only zones
  case "${path}" in
    docs/plans/* | docs/adr/* | docs/guides/* | docs/*.md \
    | .cursor/* | .github/* | README.md | CONTRIBUTING.md | BACKLOG.md \
    | AGENTS.md | RESEARCH_NOTES.md | *.md)
      echo 0
      return
      ;;
  esac

  # Tier 1 default for other code (single-module logic behind tests)
  echo 1
}