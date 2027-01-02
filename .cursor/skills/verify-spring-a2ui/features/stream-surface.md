# Stream a surface

Streaming a surface asks the showcase to compose one surface for a sentence of content and to send it as server-sent events. On the keyless profile the surface is one fixed intake the demo can submit.

## Sub-features

- `stream-keyless` streams one intake surface for the keyless sentence and does not write a ledger row.
- `stream-blank` is rejected when `content` is empty.

## How to get to it (user POV)

- `POST /a2ui/surface/stream` with `Accept: text/event-stream` and a JSON body whose `content` is the sentence to compose.
- Send `metadata.a2uiRendererCapabilities["1.0"].supportedCatalogIds` containing the basic catalog id `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`. Deprecated fallback: top-level `a2uiClientCapabilities.supportedCatalogIds`.

## Driving it with curl

Preconditions:

- Doctor passes for `http://127.0.0.1:5001`.
- `GET /api/demo/info` reports `ledger` length `0`, or you have recorded the current length so you can compare.

- **Record the ledger.** Save the baseline. Run `curl -sS --max-time 90 http://127.0.0.1:5001/api/demo/info -o /tmp/verify-spring-a2ui/evidence/stream-surface/ledger-before.json`. `.ledger` is an array. Remember its length.
- **Stream.** Post the keyless sentence. Write the body to `/tmp/verify-spring-a2ui/evidence/stream-surface/request.json` as `{"content":"Show the keyless surface","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"]}}}}`. Run `curl -sS -N --max-time 90 -D /tmp/verify-spring-a2ui/evidence/stream-surface/headers.txt -o /tmp/verify-spring-a2ui/evidence/stream-surface/body.txt -X POST http://127.0.0.1:5001/a2ui/surface/stream -H 'Content-Type: application/json' -H 'Accept: text/event-stream' -d @/tmp/verify-spring-a2ui/evidence/stream-surface/request.json`. Headers contain `200` and `text/event-stream`. The body contains `event:createSurface`, `event:updateComponents`, `event:updateDataModel`, `Keyless showcase`, `submit_change`, `Submit for review`, `/notes`, `/rollback`, `/risk`, `event:done`, and `data: [DONE]`. The body does not contain `event:error`.
- **Confirm no ledger write.** Run `curl -sS --max-time 90 http://127.0.0.1:5001/api/demo/info -o /tmp/verify-spring-a2ui/evidence/stream-surface/ledger-after.json`. `.ledger` length equals the baseline.
- **Reject a blank sentence.** Run `curl -sS -N --max-time 90 -D /tmp/verify-spring-a2ui/evidence/stream-surface/blank-headers.txt -o /tmp/verify-spring-a2ui/evidence/stream-surface/blank-body.txt -X POST http://127.0.0.1:5001/a2ui/surface/stream -H 'Content-Type: application/json' -H 'Accept: text/event-stream' -d '{"content":"","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"]}}}}'`. The body contains `event:error` and `CONTENT_REQUIRED`.

## Gotchas

- The stream is finished when `event:done` arrives. If `curl` is still running after that, kill that `curl` pid.
- A rejected stream still ends with `event:done`. The failure is `event:error`, not a missing done event.
- Lifecycle events may precede the surface. Their presence is not the proof, and their absence is not a failure.
- A default-profile process needs a provider key and will not return this fixed text. Doctor must show the keyless profile before this recipe.
- `X-A2UI-Request-Id` correlates the stream. It does not dedupe it.
