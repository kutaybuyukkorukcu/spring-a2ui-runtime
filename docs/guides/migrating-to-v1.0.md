# Migrating to A2UI v1.0

This guide covers the hard cutover from A2UI v0.9.1 (library `2.2.x`) to v1.0 (library **`3.0.0`**). spring-a2ui is a Spring GenUI backend runtime. Stay on **`2.2.x`** for A2UI v0.9.1.

The protocol pin is A2UI v1.0 (current/stable per a2ui.org versions.json), as shipped in @a2ui/web_core / @a2ui/react 0.16.1, built from upstream commit [7a776e7a4](https://github.com/a2ui-project/a2ui/commit/7a776e7a476b61215ec68c6511f3b8f1921d6e24). Checked on 2026-11-28: [versions.json](https://a2ui.org/specification/versions.json) still marks v1.0 current, and 0.16.1 is still the npm `latest` for both packages.

v0.9.1 stays on the **`2.x`** line. There is no dual-protocol parser in `3.x`. A body with `"version":"v0.9.1"` fails `UNSUPPORTED_VERSION`.

## What breaks

| Area | v0.9.1 (`2.2.x`) | v1.0 (`3.0.0`) |
| ---- | -------------- | ------------------------ |
| Envelope version | `"version":"v0.9.1"` | `"version":"1.0"` |
| Basic catalog id | `https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json` | `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json` |
| Catalog route | `GET /a2ui/catalogs/basic-v0.9` | `GET /a2ui/catalogs/basic` |
| Inbound event type | `A2UiUserAction` / `A2UiClientEvent` | `A2UiAction` / `A2UiRendererToAgentMessage` |
| Handler names | `actionNames()` → `Set<String>` | `eventNames()` → `Set<A2UiEventName>` |
| Success body | `A2UiActionResponse` object (`accepted`, `messages`, …) | HTTP 200 JSON **array** of agent→renderer envelopes |
| Data binding | `{"path":"/field"}` | `{"@path":"/field"}` |
| Text `variant` | `h1` … `h5` | `caption` or `body` |
| TextField `value` | schema-required | `label` and `value` are required. A label-only TextField fails `MISSING_REQUIRED_PROP` |
| Component envelope keys | component fields use bare names where the catalog defines them | `@checks`, `@catalogId`, `@accessibility`, and `@metadata`. Bare `checks`, `catalogId`, `accessibility`, and `metadata` fail `UNKNOWN_PROP`. `@metadata.extensions` keys are UAX #31 identifiers; a key such as `123start_with_number` fails `UNKNOWN_PROP`. `createSurface.catalogId` and a function call's `catalogId` stay bare |
| Component `id` | any non-blank string (`title-txt`, `user-card`) | a UAX #31 identifier. `user_card` and `_id` are valid. `user-card` fails `INVALID_COMPONENT_ID` at compose and at template assemble |
| `createSurface.theme` | accepted on the message | removed. A payload that still sends `theme` fails parse |
| Button action | event name only, for routing | `action.event.name` is an event; `action.functionCall` is a catalog function (`@call`) |
| Action fields | `sourceComponentId`, `timestamp`, and `context` may be omitted | All three are required. A missing one is HTTP 400 `INVALID_CLIENT_EVENT` |
| Error details | `routeKey` (`surfaceId` + `:` + name) plus `surfaceId` and `actionName` | `routeKey` is removed. `surfaceId` and `actionName` stay separate fields |
| `a2ui.action.executed` | One count per handled event, no tags | Also counts idempotent replays (`outcome=duplicate`) and renderer `error` acks (`kind=error`). Tags are `kind`, `outcome`, `name` |
| `a2ui.policy.rejected` | Every action rejection, tag `reason` only | Confirmation and hidden-component denies only (`reason` `confirmation` or `component`) |
| `a2ui.runtime.action.event` | Untagged counter | Tags `kind`, `outcome` (`executed` or `duplicate`), and `name` |

`A2UiAction` still has no `catalogId`. Response validation still infers the catalog from the first `createSurface`, otherwise the basic v1.0 catalog.

## Events

`POST /a2ui/actions` is still the only renderer→agent ingress.

```json
{
  "version": "1.0",
  "action": {
    "name": "approve",
    "surfaceId": "main",
    "sourceComponentId": "btn_approve",
    "timestamp": "2026-10-31T12:00:00Z",
    "context": {}
  }
}
```

Declare the names your buttons emit:

```java
@Override
public Set<A2UiEventName> eventNames() {
    return Set.of(new A2UiEventName("approve"));
}

@Override
public boolean supports(A2UiAction action) {
    return "approve".equals(action.name());
}

@Override
public List<A2UiMessage> handle(A2UiAction action, String requestId) {
    return List.of();
}
```

An empty allow-list stays fail-open for events. A non-empty list denies unknown names with **400** `UNKNOWN_ACTION` before `supports()`. Confirmation is unchanged: **409** `CONFIRMATION_REQUIRED` until `context.confirmed` is boolean `true` or the string `"true"`.

Send `X-A2UI-Idempotency-Key` when a retry must not run the handler again. The same caller and the same key replay the stored HTTP result, including a 409, when `name`, `surfaceId`, `sourceComponentId`, and `context` match. A different authenticated principal with that key runs the handler. A different payload on that key from the same caller is HTTP 400 `INVALID_CLIENT_EVENT` and does not replace the stored result. A confirmed retry is a **new** call. Omit the header and every POST runs. The default caller scope is the servlet principal name, or the unauthenticated anonymous scope when there is no principal. Anonymous callers still dedupe among themselves. A principal named `anonymous` does not share that bucket. The map is process-local (cap 1024, 10 minutes). A restart runs the handler again. A second request that arrives while the first is still running waits up to 30 seconds, then fails, and does not cancel the first call.

## Functions

Basic-catalog functions (`openUrl`, `required`, `formatDate`, …) stay on the host frontend when the renderer runs them locally. They default to `rendererOnly`. A conforming renderer without a local implementation sends `callAgentFunction` with a required `catalogId` ([#3735](https://github.com/a2ui-project/a2ui/pull/3735)). Omitted `catalogId` is `INVALID_FUNCTION_CALL`. A registered `A2UiAgentFunction` for that pair executes; otherwise HTTP **200** carries `INVALID_FUNCTION_CALL`. That is not `UNKNOWN_ACTION`.

A server function is a catalog entry with `allowedCallers: rendererOrAgent`, or `rendererOnly` when you rely on renderer forwarding, plus an `A2UiAgentFunction` bean. Identity is the pair `(catalogId, @call)`, not a colon-joined string.

```java
@Bean
A2UiAgentFunction quote() {
    return new A2UiAgentFunction() {
        @Override
        public A2UiFunctionId id() {
            return new A2UiFunctionId("https://example.com/catalogs/host/1.0", "quote");
        }

        @Override
        public A2UiFunctionResult invoke(A2UiAgentFunctionRequest request) {
            return new A2UiFunctionResult.Ok(Map.of("total", 1));
        }
    };
}
```

The frontend calls it with `callAgentFunction` and a required `catalogId`. A call without `catalogId` gets `INVALID_FUNCTION_CALL`. The runtime returns one `agentFunctionResponse` that copies `functionCallId`. Unknown functions are HTTP 200 `UNKNOWN_FUNCTION`. A bean that throws is HTTP 200 `FUNCTION_FAILED` with message `Function execution failed`, not HTTP 500 `ACTION_FAILED`. A bean that is `agentOnly`, requires user activation, is missing from the catalog, or is duplicated fails startup. A `rendererOnly` or `rendererOrAgent` bean is allowed when the catalog entry matches.

`agentOnly` inside a component fails assemble with `INVALID_FUNCTION_CALL`. `rendererOnly` and `rendererOrAgent` inside a component are valid and are not checked against `eventNames()`.

To ask the frontend to run a function, return `callRendererFunction` (or emit it on the SSE stream). The target and every call nested in its `args` must be `agentOnly` or `rendererOrAgent`. That covers `@call` objects and `${...}` calls in a `formatString` template. A nested `rendererOnly` or `requiresUserActivation` call fails with `INVALID_FUNCTION_CALL` before the frame is sent. The runtime remembers `functionCallId` in this process. A later `POST /a2ui/actions` with `rendererFunctionResponse` and that id calls `A2UiRendererFunctionResponseHandler`. An unknown id is **400** `INVALID_FUNCTION_CALL`. There is no blocking client inside the POST that emitted the call.

`functionCallId` dedupes `callAgentFunction` together with `surfaceId`. The same surface and id, with the same resolved function and the same arguments, replays. The same id on another surface runs again. A different `@call`, catalog, or arguments on that surface and id is `INVALID_FUNCTION_CALL`. `confirmed=true` does not apply to functions. A waiter on an in-flight call stops after 30 seconds. The first call keeps the slot.

## Frontend

`apps/fe-a2ui-demo` pins `@a2ui/react` and `@a2ui/web_core` **0.16.1**. `MessageProcessor` is constructed with `basicCatalog` from `@a2ui/web_core/catalogs/basic/v1` and `unifiedOutbound: true`. The outbound listener posts the renderer's envelope unchanged: an action is `{"version":"1.0","action":...}`, and `callAgentFunction` / `rendererFunctionResponse` use the same POST. Data-model seeds the demo applies after compose are `updateDataModel` messages with `"version":"1.0"`. The sample client is not part of `mvn verify`; use it for manual smoke when the owner names `mvp-demo-fe`.

## Stay on 2.2.x

Keep the `2.2.0` coordinates when the client still speaks A2UI v0.9.1. The **`3.0.0`** line does not retarget that branch.
