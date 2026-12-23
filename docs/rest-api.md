# A2UI Runtime REST API Reference

Public HTTP surface for the spring-a2ui **GenUI backend runtime**: catalog negotiation, validated surface streaming over A2UI-native SSE, and UI actions. Positioning: [Runtime](platform.md).

## Base Path

All endpoints are under `/a2ui` by default. `a2ui.web.base-path` is **unread**
(deprecated); do not expect it to change the mapping.

## Endpoints

### Stream Surface (SSE)

```
POST /a2ui/surface/stream
Content-Type: application/json
Accept: text/event-stream
X-A2UI-Request-Id: <optional-client-request-id>
```

**Request:**
```json
{
  "content": "Show the next step for this case",
  "context": {
    "intent": "case-review",
    "instructions": "Use only catalog types the client advertised"
  },
  "metadata": {
    "a2uiRendererCapabilities": {
      "1.0": {
        "supportedCatalogIds": ["https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"]
      }
    }
  }
}
```

Optional sibling `metadata` is the HTTP transport-metadata carrier, matching `POST /a2ui/actions`. When `metadata.a2uiRendererCapabilities` is present, it must be an object with a `"1.0"` entry whose `supportedCatalogIds` is an array of strings (`inlineCatalogs` is accepted and ignored for negotiation). Catalog negotiation reads that `"1.0"` entry ([A2UI messages metadata](https://a2ui.org/concepts/messages/#metadata), checked 2026-12-20). Top-level `a2uiClientCapabilities` with a flat `supportedCatalogIds` list remains accepted as a deprecated fallback. If both keys are present, `metadata.a2uiRendererCapabilities["1.0"]` wins. A request with neither key still defaults to the basic catalog.

Malformed `metadata` or `a2uiRendererCapabilities` (not an object, missing `"1.0"` when the capabilities key is present, or `supportedCatalogIds` not an array of strings) is SSE `event: error` with `INVALID_CLIENT_EVENT`. Advertised catalogs that match none of the runtime catalogs stay `NO_COMPATIBLE_CATALOG`.

Optional page-slot constraint ([slots](guides/slots.md), [ADR 009](adr/009-slot-compose-constraints.md)). Omit both fields to keep today's compose path:

```json
{
  "content": "Show the KPI for this case",
  "slotId": "kpi-card",
  "slot": {
    "id": "kpi-card",
    "allowedComponents": ["Column", "Text"],
    "shape": "card",
    "data": { "caseId": "C-9" },
    "templateId": "text-card"
  }
}
```

`slotId` looks up a host `A2UiSlotDeclaration` bean. `allowedComponents` must be a non-empty subset of the negotiated catalog. After catalog validation, a component type outside that subset fails with `COMPONENT_NOT_ALLOWED`. Slot `data` is merged into `updateDataModel`.

**Response (200):** Server-Sent Events stream:
```
event: createSurface
data: {"version":"1.0","createSurface":{"surfaceId":"main","catalogId":"https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"}}

event: updateComponents
data: {"version":"1.0","updateComponents":{"surfaceId":"main","components":[{"id":"root","component":"Text","text":"Hello","variant":"body"}]}}

event: done
data: [DONE]
```

Dynamic compose may send **more than one** `updateComponents` for the same
`surfaceId` when the planner streams partial `renderA2Ui` tool arguments
(OpenAI- and Anthropic-shaped providers). Providers that deliver one complete
tool-call part (including Google GenAI and the keyless scripted model) still
emit a single `updateComponents`. See [ADR 007](adr/007-progressive-rendering.md).

A host function the frontend should run is `event: callRendererFunction`. The matching result from the agent is `event: agentFunctionResponse`. Both are v1.0 envelopes.

When `a2ui.web.stream.lifecycle-events=true`, the stream may also include
utilization events (`runStarted`, `toolProgress`, `assistantText`, `runFinished`)
before surface envelopes. See [Native SSE utilization](guides/native-sse-utilization.md).

Error events:
```
event: error
data: {"error":"Content is required","errorCode":"CONTENT_REQUIRED"}
```

| Error Code | Description |
|------------|-------------|
| CONTENT_REQUIRED | Request content is null or blank |
| INVALID_CLIENT_EVENT | `metadata` or `a2uiRendererCapabilities` is malformed |
| NO_COMPATIBLE_CATALOG | Client capabilities include no known catalog IDs |
| TRANSFORM_PARSE_FAILED | LLM output could not be parsed as A2UI messages |
| A2UI_VALIDATION_FAILED | Generated messages failed validation |
| COMPONENT_NOT_ALLOWED | A component type is hidden by surface policy, or is outside a slot `allowedComponents` subset |
| TRANSFORM_FAILED | Unexpected error during surface generation, including an unknown or invalid slot declaration |

---

### Handle Client Action

```
POST /a2ui/actions
Content-Type: application/json
X-A2UI-Request-Id: <optional-client-request-id>
X-A2UI-Idempotency-Key: <optional-event-dedupe-key>
```

The body is version `1.0` plus exactly one of `action`, `callAgentFunction`, `rendererFunctionResponse`, or `error`. Optional sibling `metadata` is the HTTP transport-metadata carrier. This is the only renderer→agent ingress.

A request without `metadata` behaves as before. When present, `metadata` must be an object. `metadata.a2uiRendererDataModel`, when present, must match the v1.0 renderer data-model shape (`version` `1.0` and `surfaces` mapping surface ids to objects). Surface object fields may be JSON `null`. Other metadata keys are ignored. A malformed carrier is HTTP 400 `INVALID_CLIENT_EVENT`. The runtime validates shape only. The host write path still owns domain truth; the renderer data model is not authority over host data.

**Request (action):**
```json
{
  "version": "1.0",
  "action": {
    "name": "submit",
    "surfaceId": "main",
    "sourceComponentId": "btn-1",
    "timestamp": "2026-05-19T12:00:00Z",
    "context": {"key": "value"}
  }
}
```

**Request (action with renderer data model):**
```json
{
  "version": "1.0",
  "action": {
    "name": "submit",
    "surfaceId": "main",
    "sourceComponentId": "btn-1",
    "timestamp": "2026-05-19T12:00:00Z",
    "context": {"key": "value"}
  },
  "metadata": {
    "a2uiRendererDataModel": {
      "version": "1.0",
      "surfaces": {
        "main": {"key": "value"}
      }
    }
  }
}
```

**Request (callAgentFunction):**
```json
{
  "version": "1.0",
  "callAgentFunction": {
    "surfaceId": "main",
    "functionCallId": "c1",
    "callFunction": {
      "@call": "quote",
      "catalogId": "https://example.com/catalogs/host/1.0",
      "args": {}
    }
  }
}
```

**Request (client error):**
```json
{
  "version": "1.0",
  "error": {
    "code": "VALIDATION_FAILED",
    "surfaceId": "main",
    "path": "/components/btn-1",
    "message": "Component failed to render"
  }
}
```

**Response (200) for an event or a renderer-error ack:** a JSON array of v1.0 agent→renderer envelopes. An empty handler result is `[]`. A renderer `error` ack is also `[]`.

**Response (200) for a function:** one `agentFunctionResponse` copying `functionCallId`, whether the call succeeded or the runtime rejected it (`UNKNOWN_FUNCTION`, `INVALID_FUNCTION_CALL`, `UNSUPPORTED_CATALOG_ID`, or the host `Failed` code). A call without `callFunction.catalogId` is `INVALID_FUNCTION_CALL`. A `rendererOnly` function runs only when the host registered an `A2UiAgentFunction` for it. Without one, the call is `INVALID_FUNCTION_CALL`.

| Status | Code | When |
| ------ | ---- | ---- |
| 400 | `UNKNOWN_ACTION` | Event name is outside a non-empty allow-list |
| 400 | `INVALID_CLIENT_EVENT` | Envelope shape is wrong, including a legacy `userAction` or `call` key, or `metadata` / `a2uiRendererDataModel` is malformed |
| 400 | `UNSUPPORTED_VERSION` | Version is not `1.0` (a v0.9.1 body fails here) |
| 400 | `INVALID_FUNCTION_CALL` | `rendererFunctionResponse` names an unknown `functionCallId` |
| 409 | `CONFIRMATION_REQUIRED` | Policy requires confirmation and `context.confirmed` is not true |
| 422 | `ACTION_NOT_HANDLED` | No handler `supports()` the event |
| 500 | `INVALID_ACTION_RESPONSE` | Handler messages failed validation |
| 500 | `ACTION_FAILED` | Unexpected failure |

`UNKNOWN_FUNCTION` is never the HTTP status for an event, and `UNKNOWN_ACTION` is never the code inside `agentFunctionResponse`.

Ingress replay is per caller. The default scope is `HttpServletRequest.getUserPrincipal().getName()`. A request with no principal uses the unauthenticated anonymous scope. Two authenticated principals that send the same `X-A2UI-Idempotency-Key` and the same event body each run the handler; the second does not receive the first caller's stored result. The same rule applies to `functionCallId` on one `surfaceId`. The same caller retrying still replays. Anonymous callers still dedupe among themselves. A principal named `anonymous` does not share that unauthenticated bucket. A host that needs a different identity registers an `A2UiCallerScopeResolver` bean. The maps stay process-local (cap 1024, 10 minutes).

---

### Get Basic Catalog

```
GET /a2ui/catalogs/basic
Accept: application/json
```

**Response (200):** The vendored A2UI basic catalog (v1.0) as a JSON Schema document. Catalog id: `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`.

This endpoint serves the **bootstrap** catalog. Hosts author production catalogs that match their design system and register those schemas with the runtime via `A2UiCatalogContribution` for validate/generate ([registering catalogs](guides/registering-catalogs.md), [catalog ownership](platform.md#catalog-ownership-a2ui-aligned)).

Optional `createSurface.sendDataModel` (default `false`): when `true`, the [v1.0 messages spec](https://a2ui.org/concepts/messages/) requires the renderer to attach the surface data model as `a2uiRendererDataModel` in **transport metadata** on every renderer→agent message. On this HTTP API that metadata is the optional sibling `metadata` object on `POST /a2ui/actions` ([ADR 004](adr/004-action-and-function-identity.md)). Hosts that set the flag must send a conforming renderer; the runtime does not remember `sendDataModel` after the stream ends.

---

## Common Headers

| Header | Direction | Description |
|--------|-----------|-------------|
| `X-A2UI-Request-Id` | Request/Response | Client-provided or server-generated correlation ID. Not a dedupe key. |
| `X-A2UI-Idempotency-Key` | Request | Process-local event replay key, scoped to the caller and paired with whether confirmation was satisfied |

## Configuration Properties

| Property | Default | Description |
|----------|---------|-------------|
| `a2ui.web.enabled` | `true` | Enable/disable all web endpoints |
| `a2ui.web.base-path` | `/a2ui` | **Unused / deprecated** — property exists, not applied |
| `a2ui.web.stream.enabled` | `true` | Enable/disable SSE streaming endpoint |
| `a2ui.web.stream.timeout-ms` | `120000` | **Unused / deprecated** — property exists, not applied |
| `a2ui.web.stream.lifecycle-events` | `false` | Emit run/text/tool utilization events on the stream |
| `a2ui.web.actions.enabled` | `true` | Enable/disable action handling endpoint |
| `a2ui.web.catalog.enabled` | `true` | Enable/disable catalog serving endpoint |
| `a2ui.web.runtime.generation-mode` | `dynamic` | Surface generation mode: `template` or `dynamic`. Library default is `dynamic`; set explicitly in apps. See [Getting started](guides/getting-started.md) and [Dynamic Generative UI](guides/dynamic-generative-ui.md). |
| `a2ui.web.runtime.compose-parallelism` | `8` | Planner-hop pool size in dynamic mode. `1` is the floor. A full pool runs that request's planner on the calling thread. Template mode does not create the pool. |
| `a2ui.runtime.deterministic.response-format` | `JSON_OBJECT` | `NONE` or `JSON_OBJECT`. Dynamic generation resolves this to `NONE`. `JSON_SCHEMA` is not a value. |
| `a2ui.web.runtime.model-name` | _(from Spring AI)_ | Override for model name in usage reports |

Optional companion module `a2ui-agent-starter` adds `a2ui.agent.enabled` and `a2ui.agent.max-tool-rounds`. See [agent starter](guides/agent-starter.md).
