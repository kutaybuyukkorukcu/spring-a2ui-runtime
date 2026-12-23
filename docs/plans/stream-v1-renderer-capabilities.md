# Stream v1.0 renderer capabilities

**Status:** in flight on `cursor/stream-v1-renderer-capabilities-64e4`

**Branch:** `cursor/stream-v1-renderer-capabilities-64e4` → `main`

## In

- `POST /a2ui/surface/stream` accepts optional sibling `metadata.a2uiRendererCapabilities` keyed by protocol version, matching [A2UI messages metadata](https://a2ui.org/concepts/messages/#metadata) and [Advertise renderer capabilities](https://a2ui.org/guides/client-integration/).
- Top-level `a2uiClientCapabilities` (flat `supportedCatalogIds`, v0.9.1 name) stays as a deprecated fallback.
- When both are present, `metadata.a2uiRendererCapabilities["1.0"]` wins.
- Malformed `metadata` or `a2uiRendererCapabilities` fails with SSE `INVALID_CLIENT_EVENT`.
- Vite demo sends the v1.0 key.
- HTTP behavior tests, structural guardrail, docs, CHANGELOG.

## Out

- Removing the legacy key
- Agent starter (#92), data-model sync (#91), slot layer (#93)
- Actions endpoint behavior
- Responses API
- Version bump

## Done when

- HTTP tests cover v1.0 only, legacy only, both (v1.0 wins), and malformed metadata
- Showcase E2E stays green
- `mvn verify -B -ntp` is green

## Constraints

- Mirror the sibling-`metadata` pattern on `POST /a2ui/actions` ([ADR 004](../adr/004-action-and-function-identity.md), [REST API](../rest-api.md))
- Existing error codes only
- Product language in docs and commits
