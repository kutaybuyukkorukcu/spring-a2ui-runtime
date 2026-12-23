# ADR 004: Action and function identity

| Status | Accepted |
|--------|----------|
| Date | 2026-10-31 (HTTP data-model sync amended 2026-12-19; caller-scoped idempotency amended 2026-12-20) |
| Deciders | spring-a2ui maintainers |
| Complements | [ADR 001](001-streaming-surface-generation.md) (native SSE, fail-fast) · [ADR 002](002-in-product-surfaces.md) (in-product steps and page regions; host-owned writes) · [ADR 003](003-catalog-scoped-fail-fast.md) (catalog inferred for response validation; no `catalogId` on the inbound event) |

Library **`3.0.0`** line on `main`. Protocol A2UI **v1.0** ([versions.json](https://a2ui.org/specification/versions.json) status **current**). This ADR decides identity and the event/function execution split. It does not reopen ADR 001, 002, or 003.

The implementation pin is A2UI v1.0 (current/stable per a2ui.org versions.json), as shipped in `@a2ui/web_core` / `@a2ui/react` 0.16.1, built from upstream commit `7a776e7a476b61215ec68c6511f3b8f1921d6e24`. Checked on 2026-11-28 against [versions.json](https://a2ui.org/specification/versions.json) and [that commit](https://github.com/a2ui-project/a2ui/commit/7a776e7a476b61215ec68c6511f3b8f1921d6e24). It does not float `main`.

**Component envelope keys (v1.0 Current).** Mixin keys on a component use `@checks`, `@catalogId`, `@accessibility`, and `@metadata` only. Bare `checks`, `catalogId`, `accessibility`, and `metadata` are rejected. `createSurface.catalogId` and a function call's `catalogId` on the wire stay bare ([evolution guide §2.9](https://a2ui.org/specification/v1.0-evolution-guide/)). Compose and validation follow the vendored schemas at the pin; we do not accept bare mixin keys.

## Context

The execute path today is one pipe. `POST /a2ui/actions` carries `{ "action": { "name", "surfaceId", … } }`. `A2UiActionService` admits the call, the first `A2UiActionHandler.supports()` wins, and the host returns envelopes. Govern uses three different strings for one idea:

| Layer | Key today |
|-------|-----------|
| Allow-list, assemble fail-fast, planner block | event **name** (`A2UiActionHandler.actionNames()`), commit `f62384f` |
| Handler routing | first `supports()`; hosts may also read `surfaceId` (showcase requires `"main"`) |
| Error-detail `routeKey` | `surfaceId + ":" + name` in `A2UiActionService` only |

An empty allow-list stays fail-open. `requestId` (`X-A2UI-Request-Id`) is echoed. It is not a dedupe key. Every POST calls `handle()`.

The v0.9 basic catalog already allows a component `action` to be `event` or `functionCall`. Allow-list extraction reads `event.name` and ignores `functionCall`. There is no function RPC on the stream. `A2UiCatalogContribution` has component schemas and no `functions` map.

v1.0 makes the split real ([protocol](https://a2ui.org/specification/v1.0-a2ui/), [evolution guide](https://a2ui.org/specification/v1.0-evolution-guide/)):

- A component `action` is one of `event` (dispatched to the agent) or `functionCall` (a catalog function).
- Renderer→agent envelopes are exactly one of `action`, `callAgentFunction`, `rendererFunctionResponse`, `error`, plus `"version": "1.0"` (`renderer_to_agent.json`).
- Agent→renderer envelopes add `callRendererFunction` and `agentFunctionResponse` beside the surface ops (`agent_to_renderer.json`).
- A function call is `{ "@call", "catalogId"?, "args"? }`. `catalogId` is required on `callRendererFunction` and optional otherwise. Resolution order is the call's `catalogId`, then the surface default, then an error. There is no fallback to capability-advertised catalogs.
- `allowedCallers` is `rendererOnly` (default), `agentOnly`, or `rendererOrAgent`. `requiresUserActivation: true` forces `rendererOnly` (basic `openUrl`).
- `functionCallId` correlates one invocation. The response copies it. It is not an event field.
- The basic v1 catalog (`catalogs/basic/v1/catalog.json`, id `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`) defines 14 functions (`required`, `regex`, `length`, `numeric`, `email`, `formatString`, `formatNumber`, `formatCurrency`, `formatDate`, `pluralize`, `openUrl`, `and`, `or`, `not`). None set `allowedCallers`, so they are `rendererOnly`. `openUrl` sets `requiresUserActivation`.

The wire version const is `"1.0"`. It is not `"v1.0"`. v0.9.1 envelopes in this runtime use `"v0.9.1"`. Those are different strings, and 3.0.0 follows the v1.0 schema.

`A2UiSurfaceBuffer` lives for one stream run. This runtime does not remember `surfaceId → catalogId` after the response is sent. ADR 002 stays: we are not a datastore.

## Decision

Two identities, two registries, two admission codes. An event name and a function id are not interchangeable.

### Event identity is the event name

The govern key for an event is `A2UiEventName`, the `action.event.name` / inbound `action.name` string.

That key is what the planner may emit, what assemble deny-unknown checks, what `POST` admits before `supports()`, and what metrics may tag. `surfaceId`, `sourceComponentId`, `context`, `userMessage`, and `metadata` ride on the payload. They are not part of the key.

`supports(A2UiAction)` stays first-match. A host may still narrow on `surfaceId` inside `supports()`, as the showcase does for `"main"`. The runtime does not require a surface-qualified registration.

Empty `eventNames()` union stays fail-open for **events only**. That is the contract from `f62384f`. This ADR does not flip it.

Error details keep `surfaceId` and `actionName` as separate fields. The joined `routeKey` string is not an identity and is not a metric tag. The 3.0.0 error body drops `routeKey`.

Meter tags for an event are `kind=event`, `outcome`, and `name`. `name` is the declared event name, or the literal `unknown` when the name was not declared. Raw client strings and `surfaceId` are not tags. `surfaceId` may appear in structured logs. `context` must not (it is payload, and it can carry product data). See [ops and diagnostics](../guides/ops-and-diagnostics.md).

Event names stay schema strings. v1.0 UAX #31 applies to catalog component names, function names, and argument keys. It is not added on top of `action.name`.

### Function identity is the pair `(catalogId, @call)`

`A2UiFunctionId` is `catalogId` plus `@call`. It is a value type, not a colon-joined string. Catalog ids are URLs (`https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`) and contain colons, so `catalogId:call` cannot be split again.

Resolution:

1. Use `catalogId` on the call when it is present.
2. At **assemble**, if it is absent, use the surface `catalogId` being assembled (component override, then surface default). If neither exists, fail with the existing `MISSING_CATALOG_ID`. Do not fall back to the basic catalog or to advertised capabilities.
3. At **ingress** (`callAgentFunction`), `catalogId` is **required**. Conforming v1.0 renderers always set it, including when the surface default applied on the client ([a2ui-project/a2ui#3735](https://github.com/a2ui-project/a2ui/pull/3735)). If it is absent or blank, respond `INVALID_FUNCTION_CALL`. There is no fallback to a surface default, advertised capabilities, or omission heuristics. This process has no surface table (ADR 002).

After `catalogId` is present, resolve the pair `(catalogId, @call)`:

- A registered `A2UiAgentFunction` for that pair executes.
- No bean, and the catalog defines the function: apply `allowedCallers` per the table below. A `rendererOnly` definition with no registered bean is `INVALID_FUNCTION_CALL` (the renderer should have run it locally). An `agentOnly` definition on this path is `INVALID_FUNCTION_CALL`. A `rendererOrAgent` definition with no bean is `UNKNOWN_FUNCTION`.
- No supported catalog defines the `@call` under that `catalogId`: `UNKNOWN_FUNCTION`.

`@index` is the system function in `common_types.json`. It is not a catalog function and cannot be registered as an agent function.

The event allow-list does not contain function ids. A button `functionCall` whose `@call` equals an event name is still a function. Assemble checks it against the catalog, not against `eventNames()`.

### Who runs what

`allowedCallers` is who may invoke the function. Where it runs is a separate fact. This runtime executes Java only for the agent side of `rendererOrAgent`.

| `allowedCallers` | Component `functionCall`, checks, dynamic `@call` | `callRendererFunction` (renderer runs it) | `callAgentFunction` (this runtime) |
|------------------|----------------------------------------------------|--------------------------------------------|------------------------------------|
| `rendererOnly` (default) | Allowed when the catalog defines it. The host FE runs it when it has a local implementation. | This runtime must not emit it. | The renderer sends `callAgentFunction` when it has no local implementation ([#3735](https://github.com/a2ui-project/a2ui/pull/3735)). Execute a registered `A2UiAgentFunction` when one exists. No bean → `INVALID_FUNCTION_CALL`. The renderer must not dispatch `agentOnly` or an unactivated `requiresUserActivation` function. |
| `agentOnly` | Assemble fails `INVALID_FUNCTION_CALL`. The spec forbids binding these into UI. | This runtime may emit it. The FE runs it. | `INVALID_FUNCTION_CALL`. This is not the agent-executed direction. |
| `rendererOrAgent` | Allowed. The FE runs it when the FE has a local implementation; otherwise the FE sends `callAgentFunction`. | This runtime may emit it. | Execute the registered `A2UiAgentFunction`. No bean → `UNKNOWN_FUNCTION`. |

Basic-catalog functions stay on the host FE by default. This runtime does not ship JVM implementations of `required`, `formatDate`, `openUrl`, or the rest of that list. A host may register a bean for a schema-only `rendererOnly` entry when server execution is intended.

Confirmation policy (`A2UiActionPolicy.requiresConfirmation`) applies to event names only. An agent function is not an event, so the 409 gate does not wrap it. A host that needs a confirm step for a write uses an event, or enforces it inside the function body.

### Agent-executed functions (new host seam)

Sketch only. Not implemented in this ADR.

Catalog schema and the Java body stay two artifacts, checked against each other at startup:

- `A2UiCatalogContribution` gains `functions()`, defaulting to an empty map. Shape matches the v1.0 catalog `functions` map (name → definition, including `allowedCallers` and the args schema).
- A host who wants this runtime to run a function registers one Spring bean per function. The bean's `A2UiFunctionId` must match a catalog entry whose `allowedCallers` is `rendererOrAgent`, or `rendererOnly` (the schema default). `agentOnly` beans, beans for functions with `requiresUserActivation: true`, a missing catalog entry, a UAX #31 failure, or a second bean with the same `A2UiFunctionId` fails startup. Agent functions do not first-match the way event handlers do.

```java
public record A2UiEventName(String value) {
    public A2UiEventName {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("event name required");
        }
    }
}

public record A2UiFunctionId(String catalogId, String call) {
    public A2UiFunctionId {
        if (catalogId == null || catalogId.isBlank() || call == null || call.isBlank()) {
            throw new IllegalArgumentException("catalogId and call required");
        }
    }
}

public record A2UiAction(
        String name,
        String surfaceId,
        String sourceComponentId,
        String timestamp,
        Map<String, Object> context,
        String userMessage,
        Map<String, Object> metadata) {}

public interface A2UiActionHandler {
    boolean supports(A2UiAction action);
    List<A2UiMessage> handle(A2UiAction action, String requestId);
    default List<A2UiMessage> handle(
            A2UiAction action, String requestId, A2UiRendererDataModel rendererDataModel) {
        return handle(action, requestId);
    }
    default Set<A2UiEventName> eventNames() { return Set.of(); }
}

public record A2UiAgentFunctionRequest(
        String functionCallId,
        A2UiFunctionId id,
        String surfaceId,
        Map<String, Object> args,
        String requestId) {}

public sealed interface A2UiFunctionResult {
    record Ok(Object value) implements A2UiFunctionResult {}
    record Failed(String code, String message) implements A2UiFunctionResult {}
}

public interface A2UiAgentFunction {
    A2UiFunctionId id();
    A2UiFunctionResult invoke(A2UiAgentFunctionRequest request);
}
```

`A2UiAction` has no `catalogId`. The renderer may send `action.catalogId` on the wire; this runtime's parser ignores unknown keys, so it is dropped and does not affect routing. Response-envelope validation keeps ADR 003: infer the catalog from the first `CreateSurface` in the handler messages, otherwise the basic catalog for that wire version.

`eventNames()` replaces `actionNames()`. The old method is removed on 3.0.0 so a function `@call` cannot be dropped into the event set by habit.

Lookup of an agent function is exact on `A2UiFunctionId` after the resolution rules above.

### Renderer-executed functions

`callRendererFunction` runs on the host FE. `catalogId` is required on that envelope; emitters in this runtime always set it. `allowedCallers` must be `agentOnly` or `rendererOrAgent`. Emitting `rendererOnly` at the top level fails before the frame is sent. The same caller-boundary check applies to nested `@call` objects and `${...}` invocations inside `args` ([#4336](https://github.com/a2ui-project/a2ui/pull/4336)): a nested `rendererOnly` or unactivated `requiresUserActivation` call fails before send, with the same error as a top-level forbidden emit.

When `createSurface.sendDataModel` is `true`, the v1.0 messages spec requires the renderer to attach the surface data model as `a2uiRendererDataModel` in **transport metadata** on every renderer→agent message. The HTTP binding for this runtime is an optional sibling `metadata` object on `POST /a2ui/actions`, matching the A2A placement of transport metadata beside the message rather than inside the envelope. The same sibling `metadata` carrier on `POST /a2ui/surface/stream` holds optional `a2uiRendererCapabilities` keyed by protocol version. Catalog negotiation reads `metadata.a2uiRendererCapabilities["1.0"]` when that key is present. Top-level `a2uiClientCapabilities` remains a deprecated fallback. If both are present, the v1.0 metadata entry wins. Malformed stream `metadata` or `a2uiRendererCapabilities` is SSE `INVALID_CLIENT_EVENT`. The envelope itself stays `version` plus exactly one renderer→agent key. A request without `metadata` is unchanged. When `metadata.a2uiRendererDataModel` is present, the runtime validates the `renderer_data_model.json` shape and passes `A2UiRendererDataModel` to `A2UiActionHandler.handle(action, requestId, rendererDataModel)`. The default handler method ignores that argument. Shape is checked at the boundary. The renderer data model is not authority over host data. This process still does not remember `sendDataModel` after the stream ends (ADR 002).

SSE is server→client, and the renderer comes back on a new POST. A blocking client that waited for `rendererFunctionResponse` inside the request that is supposed to carry `callRendererFunction` cannot complete. This runtime does not offer that client.

The host returns a `callRendererFunction` envelope (from a stream, or as one element of an event POST response). The runtime mints `functionCallId` when the host did not, remembers the pair `(functionCallId → A2UiFunctionId)` in the process, and on the follow-up POST delivers the `rendererFunctionResponse` to:

```java
public interface A2UiRendererFunctionResponseHandler {
    boolean supports(A2UiFunctionId id);
    List<A2UiMessage> handle(A2UiRendererFunctionResult result, String requestId);
}

public record A2UiRendererFunctionResult(
        String functionCallId,
        A2UiFunctionId id,
        A2UiFunctionResult result) {}
```

An unknown `functionCallId` on that POST is `INVALID_FUNCTION_CALL` and does not call an event handler. The pending map is process-local. A restart, or a different instance behind a balancer, does not see it. We do not add a shared store.

### Ingress and response shape

`POST /a2ui/actions` remains the single renderer→agent ingress. The path name is historical. The body is one v1.0 renderer-to-agent envelope: `"version": "1.0"` and exactly one of `action`, `callAgentFunction`, `rendererFunctionResponse`, `error`. Optional sibling `metadata` is transport metadata, not a fifth envelope key. There is no second path for functions.

Agent→renderer stays native SSE (ADR 001). Event names gain `callRendererFunction` and `agentFunctionResponse` beside `createSurface`, `updateComponents`, `updateDataModel`, `deleteSurface`.

HTTP results:

| Case | HTTP | Body |
|------|------|------|
| Event admitted and handled | 200 | JSON array of agent-to-renderer envelopes. Empty array allowed. |
| Unknown event name (allow-list non-empty) | 400 | `A2UiErrorResponse`, code `UNKNOWN_ACTION` |
| No handler `supports()` | 422 | `ACTION_NOT_HANDLED` |
| Confirmation missing | 409 | `CONFIRMATION_REQUIRED` |
| Malformed envelope or malformed `metadata` / `a2uiRendererDataModel` | 400 | `INVALID_CLIENT_EVENT` |
| `callAgentFunction`, including unknown, forbidden caller, bad args, or success | 200 | JSON array of one `agentFunctionResponse`. `functionCallId` copied verbatim. `error.code` is `UNKNOWN_FUNCTION`, `INVALID_FUNCTION_CALL`, `UNSUPPORTED_CATALOG_ID`, or the host `Failed` code. |
| `rendererFunctionResponse` | 200 | JSON array of whatever the response handler returned (often the follow-up surface). |
| Renderer `error` | 200 | Ack, as today. `surfaceId` and `functionCallId` are mutually exclusive per schema. Not an event dispatch. |

`UNKNOWN_ACTION` is never the code for a function. `UNKNOWN_FUNCTION` is never the code for an event. A function failure is an `agentFunctionResponse` with HTTP 200 because that is the protocol message, not an admission reject of an event.

An unchecked exception from the agent function is that same HTTP 200 shape. `error.code` is `FUNCTION_FAILED` and `error.message` is `Function execution failed`. The process stores that result. A retry with the same surface and `functionCallId` replays it and does not call the function again.

`A2UiActionResponse` as a private wrapper is removed on 3.0.0. The 200 body is the protocol array so `agentFunctionResponse` and surface envelopes share one shape.

Assemble codes, fail-fast on the stream (ADR 001), same strings:

- `event.name` missing from a non-empty event allow-list → `UNKNOWN_ACTION`.
- `functionCall` / `@call` that does not resolve in the catalog (and is not `@index`) → `UNKNOWN_FUNCTION`.
- `agentOnly` bound into a component, or a `rendererOnly` function placed where only the agent may be the caller → `INVALID_FUNCTION_CALL`.
- A resolved `rendererOnly` or `rendererOrAgent` function inside a component is valid. It is not checked against `eventNames()`.

The planner dynamic suffix grows a second block, only for registered agent functions: catalog id and `@call`, with the instruction that these are function calls. The event block stays a list of event names and keeps the sentence that those names are the only legal `action.event.name`. Renderer-only catalog functions stay in the catalog text the planner already sees. They are not copied into the event allow-list.

### Rename

| Removed on 3.0.0 | Replacement |
|------------------|-------------|
| `A2UiUserAction` | `A2UiAction` (JSON `action`: `name`, `surfaceId`, `sourceComponentId`, `timestamp`, `context`, optional `userMessage`, optional `metadata`) |
| `A2UiClientEvent` | `A2UiRendererToAgentMessage` (exactly one of the four renderer→agent keys) |
| `A2UiActionHandler.actionNames()` | `eventNames()` → `Set<A2UiEventName>` |

v1.0 requires `sourceComponentId`, `timestamp`, and `context` on `action`. The parser rejects a missing one as `INVALID_CLIENT_EVENT`. The error **code string** `INVALID_USER_ACTION` stays for host domain rejects (the showcase throws it). Renaming that code is not part of this decision.

`A2UiClientEvent` and `A2UiUserAction` are deleted, not deprecated, on the 3.0.0 line. The 2.x line keeps them. There is no dual-protocol mode in 3.x (same discipline as the v0.9.1 cutover).

### Idempotency

Domain writes stay host-owned (ADR 002). The runtime does not keep an outbox, a ledger, or a cross-instance cache. Delivery is at-least-once across process death. Host services tolerate a second `handle` / `invoke` after a crash.

Inside one process, ingress dedupe is keyed as follows. Slice 4 implements the maps. The keys are fixed here.

**Events.** `X-A2UI-Request-Id` stays a correlation echo. It is not a dedupe key: a missing header is replaced with a generated id today, and a confirmation retry must not replay the 409. `surfaceId:name` is not a dedupe key; two clicks are two events.

When the client sends `X-A2UI-Idempotency-Key`, the process stores the HTTP result under:

`(callerScope, idempotencyKey, confirmationSatisfied)`

`callerScope` is the identity of the caller that posted the action. Without it, user B who reused user A's key and fingerprint would receive A's stored HTTP result, join A's in-flight call, or get HTTP 400 that leaked that the key existed. Replay is a retry of **that caller's** work, not a process-wide cache of the key.

The default `A2UiCallerScopeResolver` reads `HttpServletRequest.getUserPrincipal().getName()`. That is the servlet standard, so Spring Security and container authentication both work, and the web starter does not take a Spring Security dependency. A missing or blank principal uses `A2UiCallerScope.ANONYMOUS`. Anonymous callers still dedupe among themselves. A principal whose name is `anonymous` is a named caller and does not share that bucket. A host that needs a JWT `customer_id`, a tenant plus user, or another identity registers its own `A2UiCallerScopeResolver` bean.

`A2UiCallerScope` is required to build an event key or a function key, and `A2UiActionService.handle` / `handleClientEvent` require it. `Anonymous` is a distinct case from `Named`. A blank named scope is rejected.

`confirmationSatisfied` is true only when policy requires confirmation for that event name **and** `context.confirmed` is boolean `true` or the string `"true"`. Otherwise it is false.

The stored result is also bound to the event fingerprint: `name`, `surfaceId`, `sourceComponentId`, and canonical `context`. The same caller, key, and confirmation flag with a different fingerprint is HTTP 400 `INVALID_CLIENT_EVENT`. That rejection does not replay the first result and does not replace it.

- The same caller, pair, and fingerprint, while in flight, waits for the first result (single-flight). The waiter stops after 30 seconds. The first call keeps the slot.
- The same caller, pair, and fingerprint, after completion, replays the stored result and does not call `handle` again. A stored 409 replays as 409.
- A different caller with the same key and fingerprint runs its own `handle` and does not receive the first caller's stored result.
- A different caller with the same key and a different fingerprint also runs. It does not receive HTTP 400 for the first caller's slot.
- The confirmed retry uses the other pair, so it is a new authorized `handle`. A second confirmed POST with the same key from the same caller replays that success.
- Absent header: every event POST executes.

**Functions.** The dedupe key for `callAgentFunction` in this process is `(callerScope, surfaceId, functionCallId)`. The spec defines `functionCallId` as one invocation. The same id on two surfaces is two calls. The same id from two callers is two calls.

- Same caller, surface, and id, same resolved `A2UiFunctionId`, same args, in flight: wait, one `invoke`. The waiter stops after 30 seconds. The first call keeps the slot.
- Same caller, surface, and id, same function and args, completed: replay the stored `agentFunctionResponse`. Do not call the host again.
- A different caller with the same surface and id runs its own `invoke` and does not receive the first caller's stored result.
- Same caller, surface, and id, different `@call`, catalog, or args: `INVALID_FUNCTION_CALL`. The id is not a fresh ticket.
- Restart drops the map. The host function must still tolerate a replay.

Both maps are bounded (cap and TTL chosen and tested in the implementation). When the map cannot store a new key, the call **executes**. A full cache must not turn into a false reject of a real click. That preserves at-least-once and refuses a runtime datastore.

`functionCallId` is not accepted as an event idempotency key. Events do not have one on the wire.

### Observability tags (identity only)

Slice 5 applies this. Counters may exist earlier; the tag set may not invent a different key.

| Tag | Values |
|-----|--------|
| `kind` | `event`, `function`, `renderer_response`, `error` |
| `outcome` | `executed`, `rejected`, `duplicate`, `unhandled` |
| `name` | declared event name, function `@call`, or `unknown` |

No `surfaceId`, `functionCallId`, `requestId`, or `catalogId` tag. `catalogId` is a log field when it is a registered catalog. A latency timer uses the same tag set. Existing meter names (`a2ui.action.executed`, `a2ui.action.rejected`, `a2ui.policy.rejected`, `a2ui.runtime.action.event`) stay; they gain these tags rather than a parallel name per kind.

### Testing strategy for the implementation

**Unit**

- Parse v1.0 envelopes: version const `1.0`, exactly one renderer→agent key, required action fields, `@call` accepted, legacy `call` rejected.
- `A2UiEventName` and `A2UiFunctionId` do not compare equal. A URL catalog id round-trips without splitting on `:`.
- Event allow-list: declared name admitted; unknown name `UNKNOWN_ACTION`; empty list fail-open; a `functionCall` is invisible to that list.
- Function registry: exact pair; duplicate bean fails startup; `agentOnly` bean fails startup; omitted ingress `catalogId` is `INVALID_FUNCTION_CALL`; `rendererOnly` bean is allowed when the catalog entry is `rendererOnly` or `rendererOrAgent`.
- Assemble: unknown event and unknown function produce different codes; `agentOnly` on a button is `INVALID_FUNCTION_CALL`; a basic-catalog `openUrl` action is allowed and does not hit an event handler.
- Idempotency keys: absent event header executes twice; same caller, idempotency key, and event fingerprint replays; a different caller with that same key and fingerprint runs again; the same key with a different name, surface, source component, or context is `INVALID_CLIENT_EVENT` for that caller; confirmed retry is a second `handle`; same caller, surface, and `functionCallId` replays; a different caller with that same surface and id runs again; the same id on another surface runs again; same id with different args is `INVALID_FUNCTION_CALL`. A thrown agent function is HTTP 200 `FUNCTION_FAILED`, and the retry replays it. Anonymous callers share one scope and still dedupe among themselves. A principal named `anonymous` does not share that bucket. A host `A2UiCallerScopeResolver` bean replaces the servlet principal.

**Golden / conformance**

Vendor, at the pinned commit, `specification/v1_0/json/{renderer_to_agent,agent_to_renderer,common_types,catalog_definition}.json`, `specification/v1_0/test/cases/{renderer_messages,call_agent_function_message,call_function_message,function_response,contact_form_example.jsonl}`, and `catalogs/basic/v1/catalog.json`. Validate official fixtures against those schemas (mapping `catalog.json` to the basic catalog where the envelope schema references it). Validate a small surface this runtime assembles. Also validate vendored copies of `button_checks.json`, `checkable_components.json`, and `initial_state_validation.json` from `specification/v1_0/test/cases/`. Negative fixtures: `version` `v0.9.1`, `userAction`, `surfaceUpdate`, bare component mixin keys where the pin schema requires `@` forms, and a function call that uses `call` instead of `@call`.

**Spring integration**

- `POST /a2ui/actions` with `action` → 200 array of envelopes.
- Unknown event → 400 `UNKNOWN_ACTION`.
- `callAgentFunction` for a registered function → 200 array of one `agentFunctionResponse`, same `functionCallId`.
- Unknown function → 200 `agentFunctionResponse.error.code` `UNKNOWN_FUNCTION`, not 400 `UNKNOWN_ACTION`.
- Missing `catalogId` on `callAgentFunction` → `INVALID_FUNCTION_CALL`. `rendererOnly` target with no registered bean → `INVALID_FUNCTION_CALL`.
- SSE: a stream frame `event: callRendererFunction`; a later POST `rendererFunctionResponse` with that `functionCallId` completes the pending call; a different id does not.

**Browser**

The library suite does not run browser tests against demo apps. Hosts prove renderer integration in their own FE. Manual proof for the sample client uses `apps/fe-a2ui-demo` with `@a2ui/react` / `@a2ui/web_core` **0.16.1** when the owner names `mvp-demo-fe` (`.cursor/rules/work-lanes.mdc`). `@a2ui/react/v0_9` against v1.0 envelopes is not a passing client.

**2.x regression**

3.x is a hard cutover. It does not parse v0.9.1 as current. The `2.x` line keeps v0.9.1 and its existing suite; the implementation does not retarget that line. On the 3.0 branch, a v0.9.1 envelope fails `UNSUPPORTED_VERSION`, and the ported tests still cover event fail-open, the 409-then-confirmed retry, and catalog inference that does not read `catalogId` from `A2UiAction`.

### Rule trace

Each row is one behavior rule. The test column names the library test that fails when that rule breaks. `DocsAccuracyTest` reads this table and fails when the class or method is missing under `packages/**/src/test/java`.

Every idempotency rule and every function-resolution rule has a row. These behaviors are not rows yet: first-match `supports` when two handlers match, meter kinds `renderer_response` and `error`, the planner function block, recording `sendDataModel`, the host code `INVALID_USER_ACTION`, and the controller mapping of `ACTION_NOT_HANDLED` to HTTP 422 and `CONFIRMATION_REQUIRED` to HTTP 409.

| Rule | Test |
|------|------|
| An unknown event name on a non-empty allow-list is `UNKNOWN_ACTION` at ingress, not `UNKNOWN_FUNCTION`. | `A2UiFunctionIngressIntegrationTest.unknownEventIsUnknownAction` |
| Assemble rejects an undeclared event name with `UNKNOWN_ACTION` and an unknown function with `UNKNOWN_FUNCTION`. | `A2UiAssembleGateTest.unknownEventAndUnknownFunctionUseDifferentCodes` |
| An empty event allow-list is fail-open: an undeclared event still runs. | `A2UiActionServiceTest.shouldHandleUserAction` |
| Assemble with an empty allow-list accepts an undeclared event name. | `A2UiAssembleGateTest.emptyEventAllowListIsFailOpenForEvents` |
| An empty event allow-list does not admit an unknown function. | `A2UiAssembleGateTest.emptyEventAllowListDoesNotAdmitAnUnknownFunction` |
| A declared event name is handled. | `A2UiActionServiceTest.shouldHandleDeclaredActionWhenAllowListContainsName` |
| An unknown name is rejected before `supports`. | `A2UiActionServiceTest.shouldRejectUnknownActionBeforeSupportsWhenAllowListNonEmpty` |
| No `supports()` match is `ACTION_NOT_HANDLED`. | `A2UiActionServiceTest.shouldThrowWhenNoHandlerFound` |
| Missing confirmation is `CONFIRMATION_REQUIRED` before `supports`. | `A2UiActionServiceTest.shouldRejectUnconfirmedActionBeforeSupports` |
| Boolean `confirmed` true satisfies a required confirmation. | `A2UiActionServiceTest.shouldHandleConfirmedActionWhenPolicyRequiresConfirmation` |
| The string `true` for `confirmed` satisfies a required confirmation. | `A2UiActionServiceTest.shouldHandleConfirmedActionWhenConfirmedFlagIsStringTrue` |
| A call catalog id wins over the surface catalog at assemble. | `A2UiAssembleGateTest.functionCallCatalogIdStaysBare` |
| A component `@catalogId` selects the catalog when the call omits its catalog id. | `A2UiAssembleGateTest.componentFunctionCatalogComesFromAtCatalogId` |
| A bare `catalogId` mixin does not select the component catalog. | `A2UiAssembleGateTest.bareCatalogIdDoesNotSelectTheComponentCatalog` |
| An omitted call catalog id uses the surface catalog at assemble. | `A2UiAssembleGateTest.surfaceCatalogResolvesAnOmittedCallCatalog` |
| Assemble fails `MISSING_CATALOG_ID` when the call and the surface both lack a catalog. | `A2UiAssembleGateTest.functionCallWithoutAnyCatalogIdIsMissingCatalogId` |
| Ingress treats an omitted or blank catalog id as `INVALID_FUNCTION_CALL`. | `A2UiFunctionIngressIntegrationTest.registeredFunctionWithoutCatalogIdIsInvalidFunctionCall` |
| A registered pair runs, and the response copies `functionCallId`. | `A2UiFunctionIngressIntegrationTest.registeredFunctionReturnsOneAgentFunctionResponse` |
| Lookup is exact: the same call in another catalog does not resolve. | `A2UiAgentFunctionRegistryTest.exactPairResolves` |
| A `rendererOnly` call with no bean is `INVALID_FUNCTION_CALL`. | `A2UiFunctionIngressIntegrationTest.rendererOnlyFunctionIsInvalidFunctionCall` |
| An `agentOnly` ingress call is `INVALID_FUNCTION_CALL`. | `A2UiIngressIdempotencyTest.ingressCallerBoundaryReturnsTheCatalogCode` |
| A `rendererOrAgent` call with no bean is `UNKNOWN_FUNCTION`. | `A2UiIngressIdempotencyTest.ingressCallerBoundaryReturnsTheCatalogCode` |
| An unsupported catalog id is `UNSUPPORTED_CATALOG_ID`. | `A2UiIngressIdempotencyTest.ingressCallerBoundaryReturnsTheCatalogCode` |
| A call the catalog does not define is `UNKNOWN_FUNCTION`, not `UNKNOWN_ACTION`. | `A2UiFunctionIngressIntegrationTest.unknownFunctionIsNotUnknownAction` |
| `@index` on `callAgentFunction` is `INVALID_CLIENT_EVENT`. | `A2UiRendererToAgentParserTest.rejectsIndexAsAnAgentFunction` |
| `@index` inside a component is allowed. | `A2UiAssembleGateTest.indexCallIsNotACatalogFunction` |
| `@index` cannot be registered as an agent function. | `A2UiAgentFunctionRegistryTest.indexCannotBeRegisteredAsAnAgentFunction` |
| A `functionCall` whose call equals an event name is checked against the catalog. | `A2UiAssembleGateTest.functionCallNamedLikeAnEventIsCheckedAgainstTheCatalog` |
| `agentOnly` bound into a component is `INVALID_FUNCTION_CALL`. | `A2UiAssembleGateTest.agentOnlyOnAButtonIsInvalidAndOpenUrlIsNotAnEvent` |
| A basic-catalog `openUrl` action is allowed and is not an event. | `A2UiAssembleGateTest.agentOnlyOnAButtonIsInvalidAndOpenUrlIsNotAnEvent` |
| A duplicate bean, an `agentOnly` bean, or a `requiresUserActivation` bean fails startup. | `A2UiAgentFunctionRegistryTest.agentOnlyUserActivationAndDuplicateBeansFailStartup` |
| A bean missing from the catalog, or a call that is not a UAX #31 name, fails startup. | `A2UiAgentFunctionRegistryTest.missingCatalogEntryAndNonIdentifierFailStartup` |
| A `rendererOnly` bean is allowed when the catalog entry is `rendererOnly` or `rendererOrAgent`. | `A2UiAgentFunctionRegistryTest.rendererOnlyBeanRunsAndRendererOnlyWithoutBeanIsForbidden` |
| A forwarded `rendererOnly` call runs a registered bean. A schema-only entry with no bean is `INVALID_FUNCTION_CALL`. | `A2UiRendererOnlyRoutingTest.forwardedRendererOnlyCallRunsTheRegisteredBean` |
| A schema-default `rendererOnly` bean starts. | `A2UiAgentFunctionStartupTest.schemaDefaultRendererOnlyBeanStarts` |
| Emitting `rendererOnly`, including a nested call, fails before send. `agentOnly` and `rendererOrAgent` may be emitted. | `A2UiRendererCallGuardTest.nestedCallsFollowTheAgentCallerBoundary` |
| A nested `requiresUserActivation` call fails before send. | `A2UiRendererCallGuardTest.nestedUserActivationCallIsRejected` |
| A nested call that omits its catalog id uses the surface catalog from the same batch. | `A2UiRendererCallGuardTest.nestedCallWithoutCatalogIdRunsInTheSurfaceDefaultFromTheSameBatch` |
| A forbidden nested `rendererOnly` call fails the stream before `callRendererFunction` is sent. | `A2UiFunctionIngressIntegrationTest.nestedRendererOnlyCallFailsTheStreamBeforeTheFrameIsSent` |
| Confirmation policy does not wrap `callAgentFunction`. | `A2UiIngressIdempotencyTest.confirmationPolicyDoesNotWrapAFunctionCall` |
| An event name and a function id do not compare equal. | `A2UiIdentityTest.eventNameAndFunctionIdDoNotCompareEqual` |
| A URL catalog id round-trips without splitting on a colon. | `A2UiIdentityTest.urlCatalogIdRoundTripsWithoutSplittingOnColon` |
| An action has no catalog id field. | `A2UiActionResponseTest.actionHasNoCatalogId` |
| The parser ignores a catalog id on an action and still treats the body as an event. | `A2UiRendererToAgentParserTest.ignoresCatalogIdOnAnAction` |
| An action carries no `functionCallId`, so that id is not an event dedupe key. | `A2UiActionResponseTest.actionCarriesNoFunctionCallId` |
| SSE emits `callRendererFunction`, and the matching response POST completes the pending call. | `A2UiFunctionIngressIntegrationTest.sseCallThenPostResponseCompletesThePendingCall` |
| An unknown `functionCallId` on `rendererFunctionResponse` is `INVALID_FUNCTION_CALL` and does not call the response handler. | `A2UiFunctionIngressIntegrationTest.sseCallThenPostResponseCompletesThePendingCall` |
| A missing request id header is replaced with a generated id. A present header is echoed. | `RequestCorrelationServiceTest.missingHeaderBecomesAGeneratedIdAndAPresentHeaderIsEchoed` |
| The same request id without an idempotency key runs the handler twice. | `A2UiIngressIdempotencyTest.sameRequestIdWithoutAnIdempotencyKeyExecutesTwice` |
| Without an idempotency key, two identical events both execute. The same key then replays and does not call the handler again. | `A2UiIngressIdempotencyTest.absentHeaderExecutesTwiceAndSameKeyReplays` |
| The event slot is the caller scope, the idempotency key, and whether confirmation is satisfied. A confirmed retry is a new handle. A stored 409 replays as 409. A second confirmed POST replays. | `A2UiIngressIdempotencyTest.confirmedRetryIsASecondHandleAndARepeatReplays` |
| Two authenticated principals that send the same event idempotency key and the same payload each run `handle`. The second caller does not receive the first caller's stored result. | `A2UiCallerScopedIdempotencyTest.twoPrincipalsWithTheSameEventKeyEachRunAndDoNotShareAResult` |
| Two authenticated principals that send the same `functionCallId` on the same surface each invoke the function. The second caller does not receive the first caller's stored result. | `A2UiCallerScopedIdempotencyTest.twoPrincipalsWithTheSameFunctionCallIdEachRunAndDoNotShareAResult` |
| The same principal retrying the same event key still replays and does not call `handle` again. | `A2UiCallerScopedIdempotencyTest.samePrincipalRetryingTheSameEventKeyReplaysWithoutASecondHandle` |
| The same principal retrying the same `functionCallId` still replays and does not invoke again. | `A2UiCallerScopedIdempotencyTest.samePrincipalRetryingTheSameFunctionCallIdReplaysWithoutASecondInvoke` |
| Anonymous callers share one scope and still dedupe among themselves. | `A2UiCallerScopedIdempotencyTest.anonymousCallersStillDedupeAmongThemselves` |
| Anonymous function callers share one scope and still dedupe among themselves. | `A2UiCallerScopedIdempotencyTest.anonymousFunctionCallersStillDedupeAmongThemselves` |
| A principal named `anonymous` does not share the unauthenticated bucket. | `A2UiCallerScopedIdempotencyTest.principalNamedAnonymousDoesNotShareTheUnauthenticatedBucket` |
| A second principal that reuses a key with a different payload runs. The response does not leak that the first caller holds the key. | `A2UiCallerScopedIdempotencyTest.otherPrincipalReusingAKeyWithADifferentPayloadRunsInsteadOfLeakingAConflict` |
| A host `A2UiCallerScopeResolver` bean replaces the servlet-principal default. | `A2UiCustomCallerScopeResolverTest.customResolverScopesReplayByCustomerHeader` |
| The string `true` opens the confirmed slot, including when the request id matches the unconfirmed POST. | `A2UiIngressIdempotencyTest.confirmedStringTrueOpensTheOtherSlot` |
| A different name, surface, or context under the same key is `INVALID_CLIENT_EVENT` and does not replace the stored result. | `A2UiIngressIdempotencyTest.reusedEventKeyWithADifferentPayloadIsRejected` |
| A different source component under the same key is `INVALID_CLIENT_EVENT`. Details are surface id and action name, with no joined route key. | `A2UiIngressIdempotencyTest.reusedEventKeyWithADifferentSourceComponentIsRejected` |
| The same context keys in a different order replay. | `A2UiIngressIdempotencyTest.reorderedContextWithTheSameKeyReplays` |
| A function waiter that gives up leaves the first call holding the slot. | `A2UiIngressIdempotencyTest.inFlightWaitGivesUpWhileTheFirstCallKeepsTheSlot` |
| Two concurrent calls with the same function id invoke the host once. | `A2UiIngressIdempotencyTest.concurrentCallsWithTheSameFunctionIdRunTheHandlerOnce` |
| Event and function dedupe outcomes keep one stored result across run, return, throw, join, waiter timeout, mismatch, a full map, and expiry. | `A2UiIngressMapPropertyTest.eachDeduperOutcome` |
| The join waiter defaults to 30 seconds. | `A2UiIngressIdempotencyTest.joinWaiterDefaultsToThirtySeconds` |
| The same surface and function id replays, including reordered args. Different args are `INVALID_FUNCTION_CALL`. | `A2UiIngressIdempotencyTest.sameFunctionCallIdReplaysAndDifferentArgsAreRejected` |
| The same function id with a different call or catalog is `INVALID_FUNCTION_CALL` and does not replace the stored result. | `A2UiIngressIdempotencyTest.sameFunctionCallIdWithADifferentCallOrCatalogIsRejected` |
| The same function id on two surfaces runs twice. | `A2UiIngressIdempotencyTest.sameFunctionCallIdOnTwoSurfacesBothRun` |
| A full event map executes the new key. After TTL expiry the old key runs again. A new process runs the function again. | `A2UiIngressIdempotencyTest.fullMapExecutesWithoutStoringAndANewInstanceRunsAgain` |
| A full function map executes a key it cannot store. | `A2UiIngressIdempotencyTest.fullFunctionMapExecutesWithoutStoring` |
| An unchecked function exception is `FUNCTION_FAILED` with message `Function execution failed`, and the retry replays it. | `A2UiIngressIdempotencyTest.throwingFunctionReturnsAnErrorAndTheSameIdRetriesPromptly` |
| An admitted event POST returns HTTP 200 and a JSON array. | `A2UiFunctionIngressIntegrationTest.postActionReturnsAnEnvelopeArray` |
| The envelope version const is `1.0`. | `A2UiProtocolTest.shouldExposeSupportedVersion` |
| A `v0.9.1` envelope is `UNSUPPORTED_VERSION`. | `A2UiRendererToAgentParserTest.rejectsV091Version` |
| HTTP rejects a `v0.9.1` envelope with `UNSUPPORTED_VERSION`. | `A2UiFunctionIngressIntegrationTest.v091EnvelopeIsUnsupportedVersion` |
| A renderer-to-agent body with two keys besides version is `INVALID_CLIENT_EVENT`. | `A2UiRendererToAgentParserTest.rejectsTwoKeysBesidesVersion` |
| The message type requires exactly one renderer-to-agent key. | `A2UiRendererToAgentMessageTest.shouldRejectBothPresent` |
| `@call` is accepted on a function call. | `A2UiRendererToAgentParserTest.parsesCallWithAtCall` |
| Legacy `userAction` and `call` are rejected. | `A2UiRendererToAgentParserTest.rejectsLegacyUserActionAndCallKey` |
| An action missing a required field is `INVALID_CLIENT_EVENT`. | `A2UiRendererToAgentParserTest.rejectsActionMissingRequiredFields` |
| A null client event is rejected. | `A2UiActionServiceTest.shouldThrowOnNullEvent` |
| A malformed actions POST is HTTP 400. | `A2UiActionEndpointIntegrationTest.shouldReturnErrorForNullEvent` |
| A renderer error is acknowledged and does not call an event handler. | `A2UiActionServiceTest.shouldThrowOnMissingUserAction` |
| Component mixin keys are `@` forms. Bare mixin keys are rejected. | `A2UiMessageValidatorTest.shouldAcceptAtChecksAndRejectBareChecks` |
| Official v1.0 fixtures validate against the vendored schemas. | `A2UiV1ConformanceTest.officialCasesMatchTheirSchemas` |
| Negative fixtures fail the v1 schemas. | `A2UiV1ConformanceTest.negativeFixturesFailTheV1Schemas` |
| Rejected event and function meters use kind, outcome, and name, and do not tag surface id, function id, or catalog id. | `A2UiRoutingMetersTest.unknownActionAndUnknownFunctionUseDifferentSeries` |
| A replayed event is metered as a duplicate. | `A2UiIngressIdempotencyTest.confirmedRetryIsASecondHandleAndARepeatReplays` |
| An action POST without metadata still runs, and the handler sees no renderer data model. | `A2UiRendererDataModelIngressTest.actionWithoutMetadataLeavesRendererDataModelAbsent` |
| An action POST with valid `metadata.a2uiRendererDataModel` exposes that model to the handler. | `A2UiRendererDataModelIngressTest.actionWithMetadataExposesRendererDataModelToTheHandler` |
| A JSON null field in `a2uiRendererDataModel` is accepted and reaches the handler. | `A2UiRendererDataModelIngressTest.actionWithNullFieldInRendererDataModelStillReachesTheHandler` |
| An integral field larger than a Java `long` keeps its JSON magnitude. | `A2UiRendererDataModelParserTest.parsesIntegralValuesLargerThanLong` |
| Malformed `a2uiRendererDataModel` is HTTP 400 `INVALID_CLIENT_EVENT` and does not call the handler. | `A2UiRendererDataModelIngressTest.malformedRendererDataModelIsInvalidClientEvent` |
| `metadata` that is not an object is HTTP 400 `INVALID_CLIENT_EVENT`. | `A2UiRendererDataModelIngressTest.metadataThatIsNotAnObjectIsInvalidClientEvent` |

## Alternatives rejected

**`surfaceId:name` as the event key.** The spec requires `surfaceId` to be unique for the renderer's lifetime, and hosts already mint a new one per page region they mount. The planner writes `event.name` onto a button; the surface id lives on the envelope. An allow-list of `surfaceId:name` cannot be known when the tree is composed, and it would tag a high-cardinality id (backlog slice 5 already forbids that). `surfaceId` remains available to `supports()`.

**Handler-declared route keys.** A private alias (`main:approve`, `change.approve`) is a second vocabulary. The button, the planner, and the POST would have to carry the alias, and the protocol already has a name. Hosts who need a narrower match keep it in `supports()`.

**One string bag for events and functions.** Putting `approve` and `openUrl` in `actionNames()` makes a renderer-local function fail as `UNKNOWN_ACTION`, or worse, dispatches it to a write handler. The v0.9 gap (schema accepts `functionCall`, allow-list ignores it) stays closed by separate types, not by a prefix convention.

**Colon-joined `catalogId:call`.** Catalog ids in the spec are absolute URLs. The pair is a record so the two fields cannot be sliced back apart, and so an event name cannot be passed where a function id is required.

**A server-side surface session so omitted `catalogId` can use the surface default on ingress.** That is a datastore this runtime does not own (ADR 002). Ingress requires `catalogId` on every `callAgentFunction`.

**Refusing every `callAgentFunction` for a schema-default `rendererOnly` function.** The spec routes those calls to the agent when the renderer has no local implementation ([#3735](https://github.com/a2ui-project/a2ui/pull/3735)). This runtime executes a registered bean when present and answers `INVALID_FUNCTION_CALL` when the renderer should have run the function locally and no bean exists. It does not ship default JVM bodies for the basic catalog.

**First-match `supports(name)` for functions.** Event handlers legitimately split one name by `surfaceId`. Functions are catalog definitions with one body per id. Duplicate ids fail startup.

**Blocking `callRendererFunction` inside the POST that returns it.** The HTTP pattern in the spec is four steps: POST, response carries the call, later POST carries `rendererFunctionResponse`, response carries the follow-up surface. A wait inside step 2 never observes step 3.

**Dedupe events on `requestId` or on `surfaceId:name`.** The first collides with generated ids and with the confirmation retry. The second collapses two clicks. Dedupe is opt-in via `X-A2UI-Idempotency-Key`, with the confirmed retry on a different slot.

**A durable or shared idempotency store.** That is an outbox. Process-local replay is the ingress behavior; host writes remain the source of truth.

**Process-wide idempotency keys with no caller scope.** The same `X-A2UI-Idempotency-Key` or `functionCallId` from two authenticated users would replay or join the first user's work, and a fingerprint mismatch would answer HTTP 400 that the key existed. Keys include caller scope so replay stays a retry of that caller's request.

**Dual protocol in 3.x.** Same rejection as Phase X. v0.9.1 stays on `2.x`.

## Consequences

- Host event handlers keep stable button names (`approve`, `submit_change`). They do not prefix `surfaceId`. They update `supports` / `handle` to `A2UiAction` and declare `eventNames()`. A host that declared nothing stays fail-open for events.
- Hosts that want a server function add it to the catalog `functions` map with `allowedCallers: rendererOrAgent` and register `A2UiAgentFunction`. The FE calls it with `callAgentFunction`. It does not arrive at `A2UiActionHandler`.
- Basic functions such as `openUrl` stay in the FE when the renderer implements them. A `callAgentFunction` for a `rendererOnly` function with no registered bean gets `INVALID_FUNCTION_CALL`, not a write.
- `POST` success bodies become a JSON array of v1.0 envelopes. Clients that read `A2UiActionResponse` change with the 3.0.0 bump. The showcase FE changes in the same phase, or the browser test stays skipped until a v1.0 web renderer exists.
- Operators tag `kind` and `name`, not `surfaceId`. Unknown names collapse to `unknown`.
- Two instances do not share function-call replay or pending renderer calls. Hosts who run more than one instance treat function execution as at-least-once, which they already must do across restarts.
- Ingress replay is per caller. Hosts that authenticate `POST /a2ui/actions` isolate retries by servlet principal. Hosts that leave the route anonymous share one replay bucket. A principal named `anonymous` is a named caller, not that unauthenticated bucket. Override `A2UiCallerScopeResolver` when the principal name is not the identity that should own the key.
- ADR 003's sentence "do not add `catalogId` to `A2UiUserAction`" applies to the renamed `A2UiAction`. Function catalog ids live on `A2UiFunctionId` only.
- Guides (`hosting-actions`, `action-round-trip`, REST, ops) change in the implementation PRs, not in this one.

## Confirmation

Decided for the v1.0 Current pin:

1. A conforming renderer always sends `catalogId` on `callAgentFunction`. Ingress treats a missing value as `INVALID_FUNCTION_CALL`. There is no omission fallback.
2. A conforming renderer sends `callAgentFunction` for a `rendererOnly` catalog function when it has no local implementation. This runtime executes a registered `A2UiAgentFunction` when one exists; otherwise it answers `INVALID_FUNCTION_CALL`. A host may register a bean whose catalog entry is `rendererOnly` (default) or `rendererOrAgent`.
3. Before emitting `callRendererFunction`, reject nested `@call` / `${...}` invocations in `args` that violate the agent caller boundary ([#4336](https://github.com/a2ui-project/a2ui/pull/4336)), the same way a top-level `rendererOnly` emit is rejected.
4. Component mixin keys are `@` forms only on the wire we validate and emit.
5. With `sendDataModel: true`, data-model sync follows the v1.0 transport-metadata rule. The HTTP carrier is optional sibling `metadata.a2uiRendererDataModel` on `POST /a2ui/actions`.
6. HTTP 200 success is a JSON array of v1.0 agent→renderer envelopes, and `A2UiActionResponse` is gone on 3.0.0.
7. Idempotency state is process-local. No shared cache.
8. The envelope version const is `1.0`, matching the schema, not `v1.0`.
9. `3.0.0` is not blocked on published web renderers. `fe-a2ui-demo` runs `@a2ui/react` 0.16.1. Browser checks stay outside `mvn verify`.
10. `POST /a2ui/actions` stays the only renderer→agent ingress.

## References

- [ADR 001](001-streaming-surface-generation.md), [ADR 002](002-in-product-surfaces.md), [ADR 003](003-catalog-scoped-fail-fast.md)
- [BACKLOG — A2UI v1.0 actions / functions](../../BACKLOG.md#done--a2ui-v10-actions--functions)
- [Migrating to v1.0](../guides/migrating-to-v1.0.md)
- [A2UI v1.0 protocol](https://a2ui.org/specification/v1.0-a2ui/), [evolution guide](https://a2ui.org/specification/v1.0-evolution-guide/), [messages](https://a2ui.org/concepts/messages/), [actions and functions](https://a2ui.org/concepts/actions-and-functions/), [renderer SDKs](https://a2ui.org/concepts/sdks/#renderer-sdk)
- Pin: A2UI v1.0 (current/stable per a2ui.org versions.json), as shipped in @a2ui/web_core / @a2ui/react 0.16.1, built from upstream commit [7a776e7a4](https://github.com/a2ui-project/a2ui/commit/7a776e7a476b61215ec68c6511f3b8f1921d6e24). Checked 2026-11-28: npm `latest` for both packages is still 0.16.1, published 2026-11-23 from that release commit, and the v1.0 JSON schemas there match upstream `main`.
- [Hosting actions](../guides/hosting-actions.md), [action round-trip](../guides/action-round-trip.md)
