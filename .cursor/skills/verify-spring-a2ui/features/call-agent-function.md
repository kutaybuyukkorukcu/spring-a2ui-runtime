# Call an agent function

Calling an agent function posts one `callAgentFunction` envelope. This showcase registers no agent function. A name that is not in the basic catalog returns `UNKNOWN_FUNCTION`. A basic-catalog function returns `INVALID_FUNCTION_CALL`, because those functions are renderer-only. A response that carries `value` is not available on this host.

## Sub-features

- `call-unknown-name` posts `@call` `quote` on the basic catalog. The response is HTTP 200 and `UNKNOWN_FUNCTION`.
- `call-renderer-only` posts `@call` `formatDate` on the basic catalog. The response is HTTP 200 and `INVALID_FUNCTION_CALL`.
- `call-returns-value` would post a function the host implements and read `agentFunctionResponse.value`. The host implements none. This sub-feature is unreachable.

## How to get to it (user POV)

- `POST /a2ui/actions` with `version` `1.0` and `callAgentFunction`.
- `callFunction` uses `@call` and `catalogId`. The catalog id for this host's vendored catalog is `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`.
- There is no other route that invokes an agent function.

## Driving it with curl

Preconditions:

- Doctor passes for `http://127.0.0.1:5001`.
- Use a new `functionCallId` for each post. Reusing one replays the first response.

- **Unknown name.** Body: `{"version":"1.0","callAgentFunction":{"surfaceId":"main","functionCallId":"verify-quote","callFunction":{"@call":"quote","catalogId":"https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json","args":{}}}}`. Run `curl -sS --max-time 90 -D /tmp/verify-spring-a2ui/evidence/call-agent-function/unknown.headers -o /tmp/verify-spring-a2ui/evidence/call-agent-function/unknown.json -X POST http://127.0.0.1:5001/a2ui/actions -H 'Content-Type: application/json' -H 'X-A2UI-Request-Id: verify-fn-unknown' -d '<body>'`. Status `200`. The body contains `agentFunctionResponse`, `verify-quote`, and `"code":"UNKNOWN_FUNCTION"` with message `Unknown function`. It does not contain `UNKNOWN_ACTION` and it does not contain `"value"`.
- **Renderer-only name.** Body: `{"version":"1.0","callAgentFunction":{"surfaceId":"main","functionCallId":"verify-format-date","callFunction":{"@call":"formatDate","catalogId":"https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json","args":{"value":"2026-01-01T00:00:00Z","format":"yyyy"}}}}`. Run `curl -sS --max-time 90 -D /tmp/verify-spring-a2ui/evidence/call-agent-function/renderer-only.headers -o /tmp/verify-spring-a2ui/evidence/call-agent-function/renderer-only.json -X POST http://127.0.0.1:5001/a2ui/actions -H 'Content-Type: application/json' -H 'X-A2UI-Request-Id: verify-fn-format' -d '<body>'`. Status `200`. The body contains `verify-format-date` and `"code":"INVALID_FUNCTION_CALL"` with message `Function cannot be called with callAgentFunction`. It does not contain `UNKNOWN_FUNCTION` and it does not contain `"value"`.
- **Confirm the ledger was not written.** Run `curl -sS --max-time 90 http://127.0.0.1:5001/api/demo/info -o /tmp/verify-spring-a2ui/evidence/call-agent-function/ledger-after.json`. `.ledger` length is unchanged from before these posts.
- **Value path.** Do not send a third call and call it a success. Report `call-returns-value` as unreachable: the showcase registers no agent function, and the basic catalog has no `rendererOrAgent` function to bind one to.

## Gotchas

- HTTP 200 with `agentFunctionResponse.error` is the rejection. It is not a successful invoke. Do not treat `call-unknown-name` as proof of `call-returns-value`.
- `X-A2UI-Idempotency-Key` does not dedupe a function call. The dedupe key is caller scope, `surfaceId`, and `functionCallId`. The showcase drive has no authenticated principal, so those posts share the anonymous scope. A second post with the same `functionCallId` and the same arguments replays the first error. A second post with the same id and different arguments returns `INVALID_FUNCTION_CALL` (`functionCallId was already used`).
- Omitting `catalogId` is also `INVALID_FUNCTION_CALL`. The recipes above send it.
- A host function that returns `value` needs a new showcase bean and a catalog entry whose callers include the agent. That change is outside this skill. Do not add it to make `call-returns-value` pass.
